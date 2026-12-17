@file:OptIn(ExperimentalMaterial3Api::class)

package ar.facundogirardi.gymtracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ar.facundogirardi.gymtracker.data.MUSCLE_LABELS
import ar.facundogirardi.gymtracker.data.Repo
import ar.facundogirardi.gymtracker.data.exerciseHistory
import ar.facundogirardi.gymtracker.data.personalRecords
import ar.facundogirardi.gymtracker.data.setCount
import ar.facundogirardi.gymtracker.data.volume
import ar.facundogirardi.gymtracker.data.weekly
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val monthFmt = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.forLanguageTag("es-AR"))

@Composable
fun HistoryScreen(repo: Repo, go: (Screen) -> Unit) {
    val snap by repo.snapshot.collectAsState()
    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Historial") })
        SyncLine(repo)
        if (snap.workouts.isEmpty()) Empty("Cuando termines un entrenamiento va a aparecer acá.")
        val groups = snap.workouts.groupBy { it.data.date.take(7) }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            groups.forEach { (month, list) ->
                item(key = "m$month") {
                    val label = runCatching { LocalDate.parse("$month-01").format(monthFmt).replaceFirstChar { it.uppercase() } }.getOrDefault(month)
                    Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                }
                items(list, key = { it.id }) { w ->
                    Card(Modifier.fillMaxWidth().clickableRow { go(Screen.WorkoutEdit(w.id)) }) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row {
                                Text(w.data.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Text(fmtDay(w.data.date), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text("${fmtDuration(w.data.endedAt - w.data.startedAt)} · ${w.data.setCount()} series · ${fmtNum(w.data.volume(), 0)} kg",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(w.data.exercises.joinToString(" · ") { "${snap.exercise(it.exerciseId).name} (${it.sets.size})" }, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProgressScreen(repo: Repo, go: (Screen) -> Unit) {
    val snap by repo.snapshot.collectAsState()
    val prs = remember(snap.workouts) { personalRecords(snap.workouts) }
    val weeks = remember(snap.workouts) { weekly(snap.workouts, 12) }
    val done = prs.keys.map { snap.exercise(it) }.sortedBy { it.name.lowercase() }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Progreso") })
        SyncLine(repo)
        if (snap.workouts.isEmpty()) Empty("Cuando registres entrenamientos vas a ver acá tu evolución.")
        else LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Volumen por semana (kg)", style = MaterialTheme.typography.titleSmall)
                        LineChart(weeks.map { it.week to it.volume }, bars = true, unit = "kg", modifier = Modifier.fillMaxWidth().height(150.dp).padding(top = 8.dp))
                    }
                }
            }
            item { Text("Récords personales", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            items(done, key = { it.id }) { e ->
                val p = prs.getValue(e.id)
                Card(Modifier.fillMaxWidth().clickableRow { go(Screen.ExerciseProgress(e.id)) }) {
                    Row(Modifier.padding(14.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(e.name, style = MaterialTheme.typography.titleSmall)
                            Text("${fmtNum(p.best.weight, 2)} kg × ${p.best.reps} · ${fmtDate(p.date)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Column {
                            Text("${fmtNum(p.e1rm, 1)} kg", style = MaterialTheme.typography.titleSmall)
                            Text("1RM est.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

private enum class Metric(val label: String) { E1RM("1RM estimado"), MAX("Peso máximo"), VOLUME("Volumen") }

@Composable
fun ExerciseProgressScreen(repo: Repo, exerciseId: String, onBack: () -> Unit) {
    val snap by repo.snapshot.collectAsState()
    val ex = snap.exercise(exerciseId)
    val hist = remember(snap.workouts, exerciseId) { exerciseHistory(snap.workouts, exerciseId) }
    var metric by remember { mutableStateOf(Metric.E1RM) }
    Scaffold(topBar = { TopAppBar(title = { Text(ex.name) }, navigationIcon = { TextButton(onClick = onBack) { Text("‹") } }) }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text(MUSCLE_LABELS[ex.muscle] ?: ex.muscle, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (hist.isEmpty()) {
                item { Empty("Todavía no hiciste este ejercicio.") }
                return@LazyColumn
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Metric.entries.forEach { m -> FilterChip(selected = metric == m, onClick = { metric = m }, label = { Text(m.label) }) }
                }
            }
            item {
                val pts = hist.map { it.date to when (metric) { Metric.E1RM -> it.bestE1rm; Metric.MAX -> it.maxWeight; Metric.VOLUME -> it.volume } }
                Card(Modifier.fillMaxWidth()) {
                    if (pts.size >= 2 || metric == Metric.VOLUME) {
                        LineChart(pts, bars = metric == Metric.VOLUME, unit = "kg", modifier = Modifier.fillMaxWidth().height(200.dp).padding(16.dp))
                    } else {
                        Text("Hace falta al menos dos sesiones para ver la evolución.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                val first = hist.first()
                val last = hist.last()
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile("Mejor 1RM est.", "${fmtNum(hist.maxOf { it.bestE1rm })} kg", "Epley", Modifier.weight(1f))
                    Tile("Cambio", "${if (last.bestE1rm >= first.bestE1rm) "+" else ""}${fmtNum(last.bestE1rm - first.bestE1rm)} kg", "desde ${fmtDate(first.date)}", Modifier.weight(1f))
                }
            }
            item { Text("Sesiones", style = MaterialTheme.typography.titleMedium) }
            items(hist.asReversed()) { p ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(fmtDate(p.date), Modifier.weight(1f))
                    Text("${fmtNum(p.best.weight, 2)} × ${p.best.reps}", Modifier.weight(1f))
                    Text("${fmtNum(p.volume, 0)} kg", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
