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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ar.facundogirardi.gymtracker.data.Rec
import ar.facundogirardi.gymtracker.data.Repo
import ar.facundogirardi.gymtracker.data.RoutineData
import ar.facundogirardi.gymtracker.data.User
import ar.facundogirardi.gymtracker.data.setCount
import ar.facundogirardi.gymtracker.data.streakWeeks
import ar.facundogirardi.gymtracker.data.volume
import ar.facundogirardi.gymtracker.data.weekly

@Composable
fun HomeScreen(repo: Repo, user: User, go: (Screen) -> Unit, onTab: (Tab) -> Unit) {
    val snap by repo.snapshot.collectAsState()
    val weeks = weekly(snap.workouts, 12)
    val thisWeek = weeks.last()
    val weight = snap.measurements.firstOrNull { (it.data.values["peso"] ?: 0.0) > 0 }
    val last = snap.workouts.firstOrNull()

    // Próximo día sugerido de cada rutina: el que sigue al último que se hizo.
    val suggestions = snap.routines.filter { !it.data.archived && it.data.days.isNotEmpty() }.map { r ->
        val lastOf = snap.workouts.firstOrNull { it.data.routineId == r.id }
        val idx = lastOf?.let { w -> r.data.days.indexOfFirst { it.name == w.data.dayName } } ?: -1
        r to (idx + 1) % r.data.days.size
    }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Hola, ${user.displayName.substringBefore(' ')}") })
        SyncLine(repo)
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                val active = snap.active
                if (active != null) {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Entrenamiento en curso", style = MaterialTheme.typography.titleMedium)
                            Text("${active.data.title} · empezó hace ${fmtDuration(System.currentTimeMillis() - active.data.startedAt)}")
                            Button(onClick = { onTab(Tab.TRAIN) }) { Text("Continuar") }
                        }
                    }
                } else {
                    StartCard(repo, suggestions, onStarted = { onTab(Tab.TRAIN) }, onNewRoutine = { go(Screen.RoutineEdit(null)) })
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile("Racha", "${streakWeeks(snap.workouts)}", "semanas seguidas", Modifier.weight(1f))
                    Tile("Esta semana", "${thisWeek.count}", "entrenamientos", Modifier.weight(1f))
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile("Volumen semanal", "${fmtNum(thisWeek.volume / 1000, 1)} t", "peso × reps", Modifier.weight(1f))
                    Tile("Peso corporal", weight?.let { "${fmtNum(it.data.values["peso"] ?: 0.0)} kg" } ?: "—", weight?.let { fmtDate(it.data.date) } ?: "sin datos", Modifier.weight(1f))
                }
            }
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Entrenamientos por semana", style = MaterialTheme.typography.titleSmall)
                        LineChart(weeks.map { it.week to it.count.toDouble() }, bars = true, unit = "entrenamientos", modifier = Modifier.fillMaxWidth().height(140.dp).padding(top = 8.dp))
                    }
                }
            }
            if (last != null) item {
                Card(Modifier.fillMaxWidth().clickableRow { go(Screen.WorkoutEdit(last.id)) }) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Último entrenamiento", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(last.data.title, style = MaterialTheme.typography.titleMedium)
                        Text("${fmtDay(last.data.date)} · ${fmtDuration(last.data.endedAt - last.data.startedAt)} · ${last.data.setCount()} series · ${fmtNum(last.data.volume(), 0)} kg",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(last.data.exercises.joinToString(" · ") { snap.exercise(it.exerciseId).name }, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
fun StartCard(repo: Repo, suggestions: List<Pair<Rec<RoutineData>, Int>>, onStarted: () -> Unit, onNewRoutine: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Empezar a entrenar", style = MaterialTheme.typography.titleMedium)
            suggestions.forEach { (r, day) ->
                Button(onClick = { startWorkout(repo, r, day); onStarted() }, modifier = Modifier.fillMaxWidth()) {
                    Text("${r.data.name} · ${r.data.days[day].name}")
                }
            }
            OutlinedButton(onClick = { startWorkout(repo, null, 0); onStarted() }, modifier = Modifier.fillMaxWidth()) { Text("Entrenamiento libre") }
            if (suggestions.isEmpty()) OutlinedButton(onClick = onNewRoutine, modifier = Modifier.fillMaxWidth()) { Text("Crear una rutina") }
        }
    }
}

@Composable
fun Tile(label: String, value: String, detail: String, modifier: Modifier = Modifier) {
    Card(modifier) {
        Column(Modifier.padding(14.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Medium)
            Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
