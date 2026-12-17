@file:OptIn(ExperimentalMaterial3Api::class)

package ar.facundogirardi.gymtracker.ui

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ar.facundogirardi.gymtracker.data.Rec
import ar.facundogirardi.gymtracker.data.Repo
import ar.facundogirardi.gymtracker.data.RoutineData
import ar.facundogirardi.gymtracker.data.WorkoutData
import ar.facundogirardi.gymtracker.data.WorkoutExercise
import ar.facundogirardi.gymtracker.data.WorkoutSet
import ar.facundogirardi.gymtracker.data.lastSets
import ar.facundogirardi.gymtracker.data.newWorkout
import kotlinx.coroutines.delay

fun startWorkout(repo: Repo, routine: Rec<RoutineData>?, dayIndex: Int) {
    repo.saveWorkout(Repo.newId(), newWorkout(routine, dayIndex, repo.snapshot.value.workouts))
}

/** Pestaña Entrenar: el entrenamiento en curso o, si no hay, elegir qué hacer. */
@Composable
fun TrainScreen(repo: Repo, go: (Screen) -> Unit) {
    val snap by repo.snapshot.collectAsState()
    val active = snap.active
    if (active != null) {
        WorkoutEditor(repo, active, activeMode = true, onClose = {}, go = go)
        return
    }
    val routines = snap.routines.filter { !it.data.archived && it.data.days.isNotEmpty() }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Entrenar") })
        SyncLine(repo)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Button(onClick = { startWorkout(repo, null, 0) }, modifier = Modifier.fillMaxWidth()) { Text("Empezar entrenamiento libre") }
            }
            item { Text("O elegí un día de una rutina: se cargan los ejercicios con los pesos de la última vez.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            routines.forEach { r ->
                item(key = r.id) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(r.data.name, style = MaterialTheme.typography.titleMedium)
                            r.data.days.forEachIndexed { i, d ->
                                OutlinedButton(onClick = { startWorkout(repo, r, i) }, modifier = Modifier.fillMaxWidth()) {
                                    Text("${d.name} · ${d.exercises.size} ejercicios")
                                }
                            }
                        }
                    }
                }
            }
            if (routines.isEmpty()) item {
                OutlinedButton(onClick = { go(Screen.RoutineEdit(null)) }, modifier = Modifier.fillMaxWidth()) { Text("Crear una rutina") }
            }
        }
    }
}

/** Entrenamiento ya terminado, abierto desde el historial. */
@Composable
fun WorkoutEditScreen(repo: Repo, id: String, onBack: () -> Unit, go: (Screen) -> Unit) {
    val snap by repo.snapshot.collectAsState()
    val w = snap.workouts.firstOrNull { it.id == id } ?: snap.active?.takeIf { it.id == id }
    if (w == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    WorkoutEditor(repo, w, activeMode = w.data.endedAt == 0L, onClose = onBack, go = go)
}

private data class Rest(val until: Long, val total: Int)

@Composable
fun WorkoutEditor(repo: Repo, item: Rec<WorkoutData>, activeMode: Boolean, onClose: () -> Unit, go: (Screen) -> Unit) {
    val snap by repo.snapshot.collectAsState()
    val w = item.data
    val ctx = LocalContext.current
    var picker by remember { mutableStateOf(false) }
    var rest by remember { mutableStateOf<Rest?>(null) }
    var confirmFinish by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Durante el entrenamiento la pantalla no se apaga (para ver el descanso y anotar rápido).
    val view = LocalView.current
    if (activeMode) DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(activeMode) {
        while (activeMode) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    // Siempre parte de lo último guardado: dos cambios seguidos no se pisan.
    fun update(f: (WorkoutData) -> WorkoutData) {
        val cur = (repo.snapshot.value.active?.takeIf { it.id == item.id } ?: repo.snapshot.value.workouts.firstOrNull { it.id == item.id })?.data ?: w
        repo.saveWorkout(item.id, f(cur))
    }
    fun updateEx(i: Int, f: (WorkoutExercise) -> WorkoutExercise) = update { d ->
        d.copy(exercises = d.exercises.mapIndexed { j, e -> if (j == i) f(e) else e })
    }
    fun updateSet(ei: Int, si: Int, f: (WorkoutSet) -> WorkoutSet) = updateEx(ei) { e ->
        e.copy(sets = e.sets.mapIndexed { j, s -> if (j == si) f(s) else s })
    }

    val done = w.exercises.sumOf { e -> e.sets.count { it.done } }
    val total = w.exercises.sumOf { it.sets.size }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(w.title, maxLines = 1)
                        Text(
                            if (activeMode) "⏱ ${fmtDuration(now - w.startedAt)} · $done/$total series" else "${fmtDay(w.date)} · ${fmtDuration(w.endedAt - w.startedAt)}",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = { if (!activeMode) TextButton(onClick = onClose) { Text("‹") } },
                actions = {
                    if (activeMode) Button(onClick = { confirmFinish = true }) { Text("Terminar") }
                    else TextButton(onClick = { pickDate(ctx, w.date) { d -> update { it.copy(date = d) } } }) { Text("Fecha") }
                },
            )
        },
        bottomBar = { rest?.let { r -> RestBar(r, onChange = { rest = it }) } },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { SyncLine(repo) }
            itemsIndexed(w.exercises) { ei, ex ->
                ExerciseCard(
                    name = snap.exercise(ex.exerciseId).name,
                    ex = ex,
                    prev = lastSets(snap.workouts, ex.exerciseId, excludeId = item.id),
                    canUp = ei > 0,
                    canDown = ei < w.exercises.lastIndex,
                    onMove = { dir -> update { d -> d.copy(exercises = d.exercises.toMutableList().apply { add(ei + dir, removeAt(ei)) }) } },
                    onRemove = { update { d -> d.copy(exercises = d.exercises.filterIndexed { j, _ -> j != ei }) } },
                    onSet = { si, f -> updateSet(ei, si, f) },
                    onToggleDone = { si ->
                        val nowDone = !ex.sets[si].done
                        updateSet(ei, si) { it.copy(done = nowDone) }
                        if (nowDone && activeMode && ex.restSec > 0) rest = Rest(System.currentTimeMillis() + ex.restSec * 1000L, ex.restSec)
                    },
                    onAddSet = { updateEx(ei) { e -> val l = e.sets.lastOrNull(); e.copy(sets = e.sets + WorkoutSet(reps = l?.reps ?: 0, weight = l?.weight ?: 0.0)) } },
                    onRemoveSet = { si -> updateEx(ei) { e -> e.copy(sets = e.sets.filterIndexed { j, _ -> j != si }) } },
                    onRest = { s -> updateEx(ei) { it.copy(restSec = s) } },
                    onNotes = { n -> updateEx(ei) { it.copy(notes = n) } },
                    onProgress = { go(Screen.ExerciseProgress(ex.exerciseId)) },
                )
            }
            item {
                OutlinedButton(onClick = { picker = true }, modifier = Modifier.fillMaxWidth()) { Text("＋ Agregar ejercicio") }
            }
            item {
                var notes by remember(item.id) { mutableStateOf(w.notes) }
                OutlinedTextField(notes, { notes = it; update { d -> d.copy(notes = it) } }, label = { Text("Notas del entrenamiento") }, modifier = Modifier.fillMaxWidth())
            }
            item {
                TextButton(onClick = { confirmDiscard = true }) {
                    Text(if (activeMode) "Descartar entrenamiento" else "Borrar entrenamiento", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (picker) ExercisePickerDialog(repo, onDismiss = { picker = false }) { id ->
        picker = false
        val prev = lastSets(snap.workouts, id)?.filter { !it.warmup }.orEmpty()
        val sets = if (prev.isNotEmpty()) prev.map { WorkoutSet(reps = it.reps, weight = it.weight) } else List(3) { WorkoutSet(reps = 10) }
        update { d -> d.copy(exercises = d.exercises + WorkoutExercise(exerciseId = id, sets = sets)) }
    }
    if (confirmFinish) {
        val pending = total - done
        Confirm(
            title = "Terminar entrenamiento",
            text = if (pending > 0) "Quedan $pending series sin marcar como hechas: no se guardan." else "Se guarda en tu historial.",
            confirm = "Terminar",
            onConfirm = {
                update { d ->
                    d.copy(
                        endedAt = System.currentTimeMillis(),
                        exercises = d.exercises.map { e -> e.copy(sets = e.sets.filter { it.done }) }.filter { it.sets.isNotEmpty() },
                    )
                }
                rest = null
                go(Screen.WorkoutEdit(item.id))
            },
            onDismiss = { confirmFinish = false },
        )
    }
    if (confirmDiscard) {
        Confirm(
            title = if (activeMode) "Descartar" else "Borrar",
            text = if (activeMode) "¿Descartar este entrenamiento? No se guarda nada." else "¿Borrar este entrenamiento del historial?",
            confirm = if (activeMode) "Descartar" else "Borrar",
            onConfirm = { repo.remove("workout", item.id); onClose() },
            onDismiss = { confirmDiscard = false },
        )
    }
}

@Composable
private fun ExerciseCard(
    name: String,
    ex: WorkoutExercise,
    prev: List<WorkoutSet>?,
    canUp: Boolean,
    canDown: Boolean,
    onMove: (Int) -> Unit,
    onRemove: () -> Unit,
    onSet: (Int, (WorkoutSet) -> WorkoutSet) -> Unit,
    onToggleDone: (Int) -> Unit,
    onAddSet: () -> Unit,
    onRemoveSet: (Int) -> Unit,
    onRest: (Int) -> Unit,
    onNotes: (String) -> Unit,
    onProgress: () -> Unit,
) {
    var confirmRemove by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).clickableRow(onProgress))
                if (canUp) TextButton(onClick = { onMove(-1) }) { Text("↑") }
                if (canDown) TextButton(onClick = { onMove(1) }) { Text("↓") }
                TextButton(onClick = { confirmRemove = true }) { Text("✕", color = MaterialTheme.colorScheme.error) }
            }
            if (prev != null) Text(
                "Última vez: " + prev.joinToString(" · ") { "${fmtNum(it.weight, 2)}×${it.reps}" },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            var n = 0
            ex.sets.forEachIndexed { si, s ->
                if (!s.warmup) n++
                val label = if (s.warmup) "A" else "$n"
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Tocar el número marca la serie como de aproximación (A): no cuenta para récords.
                    Surface(
                        shape = CircleShape,
                        color = if (s.warmup) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(36.dp).clickableRow { onSet(si) { it.copy(warmup = !it.warmup) } },
                    ) { Box(contentAlignment = Alignment.Center) { Text(label, fontWeight = FontWeight.Bold) } }
                    NumField(s.weight, { v -> onSet(si) { it.copy(weight = v) } }, "kg", Modifier.weight(1f))
                    NumField(s.reps.toDouble(), { v -> onSet(si) { it.copy(reps = v.toInt()) } }, "reps", Modifier.weight(1f), decimals = false)
                    FilledIconToggleButton(checked = s.done, onCheckedChange = { onToggleDone(si) }) { Text("✓") }
                    TextButton(onClick = { onRemoveSet(si) }, modifier = Modifier.width(40.dp), contentPadding = PaddingValues(0.dp)) { Text("−") }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onAddSet) { Text("＋ Serie") }
                Text("Descanso", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Select(ex.restSec, REST_OPTIONS, ::restLabel, onRest)
            }
            var notes by remember(name) { mutableStateOf(ex.notes) }
            OutlinedTextField(notes, { notes = it; onNotes(it) }, label = { Text("Notas") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
    }
    if (confirmRemove) Confirm("Quitar ejercicio", "¿Quitar $name de este entrenamiento?", "Quitar", onRemove) { confirmRemove = false }
}

/** Barra de descanso: cuenta regresiva y, al llegar a cero, vibra y suena. */
@Composable
private fun RestBar(rest: Rest, onChange: (Rest?) -> Unit) {
    val ctx = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var fired by remember(rest.until) { mutableStateOf(false) }
    LaunchedEffect(rest.until) {
        while (true) {
            now = System.currentTimeMillis()
            if (now >= rest.until && !fired) {
                fired = true
                alert(ctx)
                delay(4000)
                onChange(null)
                break
            }
            delay(250)
        }
    }
    val left = maxOf(0, ((rest.until - now + 999) / 1000).toInt())
    val over = left == 0
    Surface(color = if (over) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.inverseSurface, shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val ink = if (over) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.inverseOnSurface
                Text(if (over) "¡A la próxima serie!" else "Descanso ${fmtClock(left)}", color = ink, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { onChange(rest.copy(until = rest.until - 15_000)) }) { Text("−15", color = ink) }
                TextButton(onClick = { onChange(Rest(rest.until + 15_000, rest.total + 15)) }) { Text("+15", color = ink) }
                TextButton(onClick = { onChange(null) }) { Text("Saltar", color = ink) }
            }
            if (!over) LinearProgressIndicator(
                progress = { (left.toFloat() / rest.total).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.inverseSurface),
            )
        }
    }
}

private fun alert(ctx: Context) {
    runCatching {
        val vib = if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else ctx.getSystemService(Vibrator::class.java)
        vib?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1))
    }
    runCatching {
        val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
        tg.startTone(ToneGenerator.TONE_PROP_BEEP2, 500)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ tg.release() }, 800)
    }
}
