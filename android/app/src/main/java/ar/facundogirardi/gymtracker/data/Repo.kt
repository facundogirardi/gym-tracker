package ar.facundogirardi.gymtracker.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.util.UUID

enum class SyncState { OK, SYNCING, OFFLINE, ERROR, AUTH }

data class SyncStatus(val state: SyncState = SyncState.OK, val pending: Int = 0, val message: String = "", val lastOk: Long = 0)

/** Foto de los datos del usuario, lista para mostrar. */
data class Snapshot(
    val exercises: List<Exercise> = emptyList(),
    val exerciseMap: Map<String, Exercise> = emptyMap(),
    val routines: List<Rec<RoutineData>> = emptyList(),
    val workouts: List<Rec<WorkoutData>> = emptyList(), // terminados, del más nuevo al más viejo
    val active: Rec<WorkoutData>? = null, // entrenamiento en curso
    val measurements: List<Rec<MeasurementData>> = emptyList(), // de la más nueva a la más vieja
) {
    fun exercise(id: String) = exerciseMap[id] ?: Exercise(id, "Ejercicio borrado", "otro", "otro", custom = true)
}

@Serializable
private data class Stored(
    val cursor: Long = 0,
    val items: Map<String, Item> = emptyMap(),
    val pending: Map<String, Item> = emptyMap(),
)

/**
 * Datos del usuario con funcionamiento sin conexión. Cada cambio se guarda primero en un
 * archivo privado de la app y queda "pendiente"; después se sube con POST /api/sync, que a la
 * vez baja lo que cambió en el servidor (por ejemplo, desde la web). Se sincroniza al abrir la
 * app, después de cada cambio, al volver la conexión y cada minuto si quedó algo pendiente.
 * Conflictos: gana la edición más nueva (igual que en el servidor).
 */
class Repo(private val context: Context, private val api: Api) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()
    private val syncMutex = Mutex()
    private var file: File? = null
    private var st = Stored()
    private var catalog: List<CatalogExercise> = emptyList()
    private val decoded = HashMap<String, Pair<Long, Any>>() // caché de ítems ya decodificados
    private var debounce: Job? = null
    private var retry: Job? = null

    private val _snapshot = MutableStateFlow(Snapshot())
    val snapshot: StateFlow<Snapshot> = _snapshot
    private val _status = MutableStateFlow(SyncStatus())
    val status: StateFlow<SyncStatus> = _status

    private val catalogFile get() = File(context.filesDir, "catalog.json")

    init {
        catalog = runCatching { AppJson.decodeFromString(ListSerializer(CatalogExercise.serializer()), catalogFile.readText()) }.getOrDefault(emptyList())
        val cm = context.getSystemService(ConnectivityManager::class.java)
        runCatching {
            cm?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (file != null) requestSync(delayMs = 500)
                }
            })
        }
    }

    /** Abre los datos del usuario (cada usuario tiene su archivo) y sincroniza. */
    fun open(userId: String) {
        synchronized(lock) {
            val f = File(context.filesDir, "data-$userId.json")
            if (file?.path == f.path) return@synchronized
            file = f
            st = runCatching { AppJson.decodeFromString(Stored.serializer(), f.readText()) }.getOrDefault(Stored())
            decoded.clear()
            publish()
        }
        scope.launch {
            runCatching {
                catalog = api.catalog()
                catalogFile.writeText(AppJson.encodeToString(ListSerializer(CatalogExercise.serializer()), catalog))
                synchronized(lock) { publish() }
            }
            runCatching { api.meta() }
        }
        requestSync(0)
    }

    /** Cierra la sesión: con wipe borra los datos del teléfono (solo al salir a propósito). */
    fun close(wipe: Boolean) {
        synchronized(lock) {
            if (wipe) file?.delete()
            file = null
            st = Stored()
            decoded.clear()
            publish()
        }
    }

    val pendingCount: Int get() = synchronized(lock) { st.pending.size }

    fun <T> save(kind: String, id: String, serializer: KSerializer<T>, data: T) {
        put(Item(kind, id, stamp("$kind:$id"), deleted = false, data = AppJson.encodeToJsonElement(serializer, data)))
    }

    fun remove(kind: String, id: String) = put(Item(kind, id, stamp("$kind:$id"), deleted = true))

    fun saveWorkout(id: String, w: WorkoutData) = save(Kind.WORKOUT, id, WorkoutData.serializer(), w)

    // System.currentTimeMillis() puede repetirse en dos ediciones seguidas: updated_at siempre crece.
    private fun stamp(key: String): Long = synchronized(lock) {
        maxOf(System.currentTimeMillis(), (st.items[key]?.updatedAt ?: 0) + 1, (st.pending[key]?.updatedAt ?: 0) + 1)
    }

    private fun put(item: Item) {
        synchronized(lock) {
            if (file == null) return
            st = st.copy(
                items = if (item.deleted) st.items - item.key else st.items + (item.key to item),
                pending = st.pending + (item.key to item),
            )
            persist()
            publish()
        }
        requestSync(1500)
    }

    /** Pide una sincronización; varias seguidas se juntan en una. */
    fun requestSync(delayMs: Long = 0) {
        debounce?.cancel()
        debounce = scope.launch {
            if (delayMs > 0) delay(delayMs)
            sync()
        }
    }

    suspend fun sync(): Unit = syncMutex.withLock {
        if (synchronized(lock) { file } == null) return@withLock
        setStatus(SyncState.SYNCING)
        try {
            repeat(50) {
                val (since, sent) = synchronized(lock) { st.cursor to st.pending.values.take(500) }
                val res = api.sync(SyncRequest(since, sent.map { SyncChange(it.kind, it.id, it.updatedAt, it.deleted, it.data) }))
                val more = synchronized(lock) {
                    if (file == null) return@withLock
                    var items = st.items
                    var pending = st.pending
                    // Lo enviado deja de estar pendiente, salvo que se haya vuelto a editar mientras tanto.
                    for (it in sent) if (pending[it.key]?.updatedAt == it.updatedAt) pending = pending - it.key
                    for (r in res.rejected) pending = pending - "${r.kind}:${r.id}"
                    for (ch in res.changes) {
                        val local = pending[ch.key]
                        if (local != null && local.updatedAt > ch.updatedAt) continue // hay una edición local más nueva
                        items = if (ch.deleted) items - ch.key else items + (ch.key to ch)
                    }
                    st = Stored(res.cursor, items, pending)
                    persist()
                    publish()
                    res.more || pending.isNotEmpty()
                }
                if (res.rejected.isNotEmpty()) _status.value = _status.value.copy(message = "No se pudo guardar un registro: ${res.rejected.first().error}")
                if (!more) {
                    setStatus(SyncState.OK, lastOk = System.currentTimeMillis())
                    return@withLock
                }
            }
            setStatus(SyncState.OK, lastOk = System.currentTimeMillis())
        } catch (e: ApiException) {
            val state = when (e.code) {
                0 -> SyncState.OFFLINE
                401 -> SyncState.AUTH
                else -> SyncState.ERROR
            }
            setStatus(state, message = e.message ?: "")
            scheduleRetry()
        } catch (e: Exception) {
            setStatus(SyncState.ERROR, message = e.message ?: "Error")
            scheduleRetry()
        }
    }

    private fun scheduleRetry() {
        if (pendingCount == 0 || retry?.isActive == true) return
        retry = scope.launch {
            delay(60_000)
            sync()
        }
    }

    /** Vuelve a bajar todo del servidor; lo que no se subió todavía se conserva. */
    fun resync() {
        synchronized(lock) {
            st = Stored(0, emptyMap(), st.pending)
            decoded.clear()
            persist()
            publish()
        }
        requestSync(0)
    }

    private fun setStatus(state: SyncState, message: String = "", lastOk: Long = _status.value.lastOk) {
        _status.value = SyncStatus(state, pendingCount, message.ifBlank { if (state == SyncState.OK) "" else _status.value.message }, lastOk)
    }

    // Debe llamarse con el lock tomado. Escritura atómica: archivo temporal + rename.
    private fun persist() {
        val f = file ?: return
        val tmp = File(f.path + ".tmp")
        tmp.writeText(AppJson.encodeToString(Stored.serializer(), st))
        if (!tmp.renameTo(f)) {
            f.delete()
            tmp.renameTo(f)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> decode(item: Item, serializer: KSerializer<T>): T? {
        decoded[item.key]?.let { (ts, v) -> if (ts == item.updatedAt) return v as T }
        val data = item.data ?: return null
        val v = runCatching { AppJson.decodeFromJsonElement(serializer, data) }.getOrNull() ?: return null
        decoded[item.key] = item.updatedAt to (v as Any)
        return v
    }

    // Debe llamarse con el lock tomado.
    private fun publish() {
        val routines = ArrayList<Rec<RoutineData>>()
        val workouts = ArrayList<Rec<WorkoutData>>()
        val measures = ArrayList<Rec<MeasurementData>>()
        val custom = ArrayList<Exercise>()
        for (it in st.items.values) {
            if (it.deleted) continue
            when (it.kind) {
                Kind.ROUTINE -> decode(it, RoutineData.serializer())?.let { d -> routines += Rec(it.id, it.updatedAt, d) }
                Kind.WORKOUT -> decode(it, WorkoutData.serializer())?.let { d -> workouts += Rec(it.id, it.updatedAt, d) }
                Kind.MEASUREMENT -> decode(it, MeasurementData.serializer())?.let { d -> measures += Rec(it.id, it.updatedAt, d) }
                Kind.EXERCISE -> decode(it, ExerciseData.serializer())?.let { d -> custom += Exercise(it.id, d.name, d.muscle, d.equipment, custom = true, notes = d.notes) }
            }
        }
        val exercises = (catalog.map { Exercise(it.id, it.name, it.muscle, it.equipment, custom = false) } + custom)
            .sortedWith(compareBy(java.text.Collator.getInstance(java.util.Locale.forLanguageTag("es"))) { it.name })
        val finished = workouts.filter { it.data.endedAt > 0 }.sortedWith(compareByDescending<Rec<WorkoutData>> { it.data.date }.thenByDescending { it.data.startedAt })
        _snapshot.value = Snapshot(
            exercises = exercises,
            exerciseMap = exercises.associateBy { it.id },
            routines = routines.sortedBy { it.data.name.lowercase() },
            workouts = finished,
            active = workouts.filter { it.data.endedAt == 0L }.maxByOrNull { it.data.startedAt },
            measurements = measures.sortedByDescending { it.data.date },
        )
        _status.value = _status.value.copy(pending = st.pending.size)
    }

    companion object {
        fun newId(): String = UUID.randomUUID().toString()
    }
}
