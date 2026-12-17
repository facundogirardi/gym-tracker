package ar.facundogirardi.gymtracker.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// Mismos nombres de campo que el backend (internal/model) y la web (src/types.ts).

@Serializable
data class User(
    val id: String = "",
    val username: String = "",
    @SerialName("display_name") val displayName: String = "",
    val role: String = "member",
    @SerialName("must_change_password") val mustChangePassword: Boolean = false,
    val disabled: Boolean = false,
)

@Serializable
data class MeasureType(val key: String = "", val label: String = "", val unit: String = "")

@Serializable
data class Meta(
    val version: String = "",
    val muscles: List<String> = emptyList(),
    val equipment: List<String> = emptyList(),
    @SerialName("measure_types") val measureTypes: List<MeasureType> = emptyList(),
)

@Serializable
data class CatalogExercise(val id: String = "", val name: String = "", val muscle: String = "", val equipment: String = "")

object Kind {
    const val EXERCISE = "exercise"
    const val ROUTINE = "routine"
    const val WORKOUT = "workout"
    const val MEASUREMENT = "measurement"
}

/** Unidad de sincronización: una rutina, un entrenamiento, una medida o un ejercicio propio. */
@Serializable
data class Item(
    val kind: String,
    val id: String,
    @SerialName("updated_at") val updatedAt: Long,
    val deleted: Boolean = false,
    val data: JsonElement? = null,
    val seq: Long = 0,
) {
    val key: String get() = "$kind:$id"
}

@Serializable
data class ExerciseData(val name: String = "", val muscle: String = "otro", val equipment: String = "otro", val notes: String = "")

@Serializable
data class RoutineExercise(
    @SerialName("exercise_id") val exerciseId: String = "",
    val sets: Int = 3,
    val reps: String = "10",
    val weight: Double = 0.0,
    @SerialName("rest_sec") val restSec: Int = 90,
    val notes: String = "",
)

@Serializable
data class RoutineDay(val name: String = "", val exercises: List<RoutineExercise> = emptyList())

@Serializable
data class RoutineData(val name: String = "", val notes: String = "", val archived: Boolean = false, val days: List<RoutineDay> = emptyList())

@Serializable
data class WorkoutSet(val reps: Int = 0, val weight: Double = 0.0, val done: Boolean = false, val warmup: Boolean = false)

@Serializable
data class WorkoutExercise(
    @SerialName("exercise_id") val exerciseId: String = "",
    val notes: String = "",
    @SerialName("rest_sec") val restSec: Int = 90,
    val sets: List<WorkoutSet> = emptyList(),
)

@Serializable
data class WorkoutData(
    val date: String = "",
    @SerialName("started_at") val startedAt: Long = 0,
    @SerialName("ended_at") val endedAt: Long = 0,
    @SerialName("routine_id") val routineId: String = "",
    @SerialName("day_name") val dayName: String = "",
    val name: String = "",
    val notes: String = "",
    val exercises: List<WorkoutExercise> = emptyList(),
) {
    val title: String get() = name.ifBlank { dayName.ifBlank { "Entrenamiento libre" } }
}

@Serializable
data class MeasurementData(val date: String = "", val values: Map<String, Double> = emptyMap(), val notes: String = "")

/** Ítem ya decodificado, para mostrar. */
data class Rec<T>(val id: String, val updatedAt: Long, val data: T)

/** Ejercicio para mostrar: del catálogo o propio. */
data class Exercise(val id: String, val name: String, val muscle: String, val equipment: String, val custom: Boolean, val notes: String = "")

@Serializable
data class SyncChange(
    val kind: String,
    val id: String,
    @SerialName("updated_at") val updatedAt: Long,
    val deleted: Boolean = false,
    val data: JsonElement? = null,
)

@Serializable
data class SyncRequest(val since: Long, val changes: List<SyncChange>)

@Serializable
data class Rejected(val kind: String = "", val id: String = "", val error: String = "")

@Serializable
data class SyncResponse(
    val changes: List<Item> = emptyList(),
    val cursor: Long = 0,
    val more: Boolean = false,
    val rejected: List<Rejected> = emptyList(),
)

val MUSCLE_LABELS = mapOf(
    "pecho" to "Pecho", "espalda" to "Espalda", "hombros" to "Hombros", "biceps" to "Bíceps", "triceps" to "Tríceps",
    "antebrazos" to "Antebrazos", "cuadriceps" to "Cuádriceps", "isquios" to "Isquiotibiales", "gluteos" to "Glúteos",
    "gemelos" to "Gemelos", "abdomen" to "Abdomen", "cardio" to "Cardio", "cuerpo_completo" to "Cuerpo completo", "otro" to "Otro",
)

val EQUIPMENT_LABELS = mapOf(
    "barra" to "Barra", "mancuernas" to "Mancuernas", "maquina" to "Máquina", "polea" to "Polea", "peso_corporal" to "Peso corporal",
    "kettlebell" to "Kettlebell", "banda" to "Banda", "smith" to "Smith", "otro" to "Otro",
)

/** Medidas por defecto, por si la app arranca sin conexión antes de haber bajado /api/meta. */
val DEFAULT_MEASURES = listOf(
    MeasureType("peso", "Peso corporal", "kg"), MeasureType("grasa", "Grasa corporal", "%"),
    MeasureType("musculo", "Masa muscular", "kg"), MeasureType("cintura", "Cintura", "cm"),
    MeasureType("cadera", "Cadera", "cm"), MeasureType("pecho", "Pecho", "cm"), MeasureType("hombros", "Hombros", "cm"),
    MeasureType("brazo", "Brazo", "cm"), MeasureType("antebrazo", "Antebrazo", "cm"), MeasureType("muslo", "Muslo", "cm"),
    MeasureType("gemelo", "Gemelo", "cm"), MeasureType("cuello", "Cuello", "cm"),
)
