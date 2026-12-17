package ar.facundogirardi.gymtracker.data

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

// Cálculos de progreso: los mismos que la web (frontend/src/stats.ts).

/** Series que cuentan: hechas, que no son de aproximación y con repeticiones. */
fun List<WorkoutSet>.working() = filter { it.done && !it.warmup && it.reps > 0 }

/** 1RM estimado (Epley). Con 1 repetición es el peso levantado. */
fun e1rm(weight: Double, reps: Int) = if (reps <= 1) weight else weight * (1 + reps / 30.0)

fun List<WorkoutSet>.volume() = working().sumOf { maxOf(0.0, it.weight) * it.reps }

fun WorkoutData.volume() = exercises.sumOf { it.sets.volume() }
fun WorkoutData.setCount() = exercises.sumOf { it.sets.working().size }

data class ExercisePoint(val date: String, val maxWeight: Double, val bestE1rm: Double, val volume: Double, val best: WorkoutSet)

/** Una entrada por entrenamiento en el que se hizo el ejercicio, de la más vieja a la más nueva. */
fun exerciseHistory(workouts: List<Rec<WorkoutData>>, exerciseId: String): List<ExercisePoint> =
    workouts.asReversed().mapNotNull { w ->
        val sets = w.data.exercises.filter { it.exerciseId == exerciseId }.flatMap { it.sets.working() }
        if (sets.isEmpty()) return@mapNotNull null
        val best = sets.maxBy { e1rm(it.weight, it.reps) }
        ExercisePoint(
            date = w.data.date,
            maxWeight = sets.maxOf { it.weight },
            bestE1rm = Math.round(e1rm(best.weight, best.reps) * 10) / 10.0,
            volume = sets.sumOf { maxOf(0.0, it.weight) * it.reps },
            best = best,
        )
    }

/** Últimas series hechas de un ejercicio (para sugerir pesos). */
fun lastSets(workouts: List<Rec<WorkoutData>>, exerciseId: String, excludeId: String? = null): List<WorkoutSet>? {
    for (w in workouts) {
        if (w.id == excludeId) continue
        val ex = w.data.exercises.firstOrNull { e -> e.exerciseId == exerciseId && e.sets.any { it.done } } ?: continue
        return ex.sets.filter { it.done }
    }
    return null
}

fun weekStart(iso: String): String = runCatching {
    LocalDate.parse(iso).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString()
}.getOrDefault(iso)

data class Week(val week: String, val count: Int, val volume: Double)

/** Entrenamientos y volumen por semana, las últimas n semanas (incluye las vacías). */
fun weekly(workouts: List<Rec<WorkoutData>>, n: Int = 12): List<Week> {
    val start = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val weeks = (n - 1 downTo 0).map { start.minusWeeks(it.toLong()).toString() }
    val byWeek = workouts.groupBy { weekStart(it.data.date) }
    return weeks.map { wk -> byWeek[wk].orEmpty().let { ws -> Week(wk, ws.size, ws.sumOf { it.data.volume() }) } }
}

/** Semanas seguidas (hasta la actual) con al menos un entrenamiento. */
fun streakWeeks(workouts: List<Rec<WorkoutData>>): Int {
    val set = workouts.map { weekStart(it.data.date) }.toSet()
    var d = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    if (d.toString() !in set) d = d.minusWeeks(1) // la semana actual todavía puede sumarse
    var n = 0
    while (d.toString() in set) {
        n++
        d = d.minusWeeks(1)
    }
    return n
}

data class PersonalRecord(val date: String, val best: WorkoutSet, val e1rm: Double, val maxWeight: Double)

/** Récord personal de cada ejercicio: el mejor 1RM estimado y el peso máximo. */
fun personalRecords(workouts: List<Rec<WorkoutData>>): Map<String, PersonalRecord> {
    val out = HashMap<String, PersonalRecord>()
    for (w in workouts) for (e in w.data.exercises) for (s in e.sets.working()) {
        val v = e1rm(s.weight, s.reps)
        val cur = out[e.exerciseId]
        out[e.exerciseId] = when {
            cur == null -> PersonalRecord(w.data.date, s, v, s.weight)
            v > cur.e1rm -> PersonalRecord(w.data.date, s, v, maxOf(cur.maxWeight, s.weight))
            else -> cur.copy(maxWeight = maxOf(cur.maxWeight, s.weight))
        }
    }
    return out
}

/** Primer número de un texto de repeticiones: "8-12" → 8, "al fallo" → 0. */
fun repsTarget(reps: String): Int = Regex("\\d+").find(reps)?.value?.toIntOrNull() ?: 0

/** Entrenamiento nuevo a partir de un día de rutina (o vacío), con los pesos de la última vez. */
fun newWorkout(routine: Rec<RoutineData>?, dayIndex: Int, history: List<Rec<WorkoutData>>): WorkoutData {
    val day = routine?.data?.days?.getOrNull(dayIndex)
    val exercises = day?.exercises.orEmpty().map { re ->
        val prev = lastSets(history, re.exerciseId)?.filter { !it.warmup }.orEmpty()
        val n = maxOf(1, if (re.sets > 0) re.sets else if (prev.isNotEmpty()) prev.size else 3)
        WorkoutExercise(
            exerciseId = re.exerciseId,
            notes = re.notes,
            restSec = if (re.restSec > 0) re.restSec else 90,
            sets = List(n) { i ->
                val p = prev.getOrNull(minOf(i, prev.size - 1))
                WorkoutSet(
                    reps = repsTarget(re.reps).takeIf { it > 0 } ?: p?.reps ?: 0,
                    weight = re.weight.takeIf { it != 0.0 } ?: p?.weight ?: 0.0,
                )
            },
        )
    }
    return WorkoutData(
        date = LocalDate.now().toString(),
        startedAt = System.currentTimeMillis(),
        routineId = routine?.id.orEmpty(),
        dayName = day?.name.orEmpty(),
        name = if (routine != null && day != null) "${routine.data.name} · ${day.name}" else "",
        exercises = exercises,
    )
}
