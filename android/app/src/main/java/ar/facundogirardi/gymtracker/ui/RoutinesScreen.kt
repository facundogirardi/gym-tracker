@file:OptIn(ExperimentalMaterial3Api::class)

package ar.facundogirardi.gymtracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ar.facundogirardi.gymtracker.data.Kind
import ar.facundogirardi.gymtracker.data.Repo
import ar.facundogirardi.gymtracker.data.RoutineData
import ar.facundogirardi.gymtracker.data.RoutineDay
import ar.facundogirardi.gymtracker.data.RoutineExercise

@Composable
fun RoutinesScreen(repo: Repo, onBack: () -> Unit, go: (Screen) -> Unit, onStarted: () -> Unit) {
    val snap by repo.snapshot.collectAsState()
    var showArchived by remember { mutableStateOf(false) }
    val list = snap.routines.filter { showArchived || !it.data.archived }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Rutinas") },
            navigationIcon = { TextButton(onClick = onBack) { Text("‹") } },
            actions = { TextButton(onClick = { go(Screen.RoutineEdit(null)) }) { Text("＋ Nueva") } },
        )
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (list.isEmpty()) item { Empty("Armá tu rutina con sus días (por ejemplo «Día A: pecho y tríceps») y los ejercicios de cada día.") }
            items(list, key = { it.id }) { r ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(r.data.name + if (r.data.archived) " (archivada)" else "", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = { go(Screen.RoutineEdit(r.id)) }) { Text("Editar") }
                        }
                        r.data.days.forEachIndexed { i, d ->
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(d.name, style = MaterialTheme.typography.titleSmall)
                                        Text(d.exercises.joinToString(" · ") { "${snap.exercise(it.exerciseId).name} ${it.sets}×${it.reps.ifBlank { "?" }}" }.ifBlank { "Sin ejercicios" },
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Button(onClick = { startWorkout(repo, r, i); onStarted() }) { Text("Empezar") }
                                }
                            }
                        }
                    }
                }
            }
            if (snap.routines.any { it.data.archived }) item {
                TextButton(onClick = { showArchived = !showArchived }) { Text(if (showArchived) "Ocultar archivadas" else "Mostrar archivadas") }
            }
        }
    }
}

@Composable
fun RoutineEditScreen(repo: Repo, id: String?, onBack: () -> Unit) {
    val snap by repo.snapshot.collectAsState()
    val existing = id?.let { rid -> snap.routines.firstOrNull { it.id == rid } }
    var d by remember { mutableStateOf(existing?.data ?: RoutineData(days = listOf(RoutineDay("Día A")))) }
    var pickFor by remember { mutableStateOf<Int?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun day(i: Int, f: (RoutineDay) -> RoutineDay) { d = d.copy(days = d.days.mapIndexed { j, x -> if (j == i) f(x) else x }) }
    fun ex(di: Int, ei: Int, f: (RoutineExercise) -> RoutineExercise) = day(di) { x -> x.copy(exercises = x.exercises.mapIndexed { j, e -> if (j == ei) f(e) else e }) }

    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (existing != null) "Editar rutina" else "Nueva rutina") },
            navigationIcon = { TextButton(onClick = onBack) { Text("‹") } },
            actions = {
                TextButton(onClick = {
                    if (d.name.isBlank()) { error = "Poné un nombre a la rutina"; return@TextButton }
                    repo.save(Kind.ROUTINE, existing?.id ?: Repo.newId(), RoutineData.serializer(), d)
                    onBack()
                }) { Text("Guardar") }
            },
        )
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                OutlinedTextField(d.name, { d = d.copy(name = it) }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth(), isError = error != null)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
            item { OutlinedTextField(d.notes, { d = d.copy(notes = it) }, label = { Text("Notas") }, modifier = Modifier.fillMaxWidth()) }
            d.days.forEachIndexed { di, dayV ->
                item(key = "day$di") {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(dayV.name, { v -> day(di) { it.copy(name = v) } }, label = { Text("Día") }, singleLine = true, modifier = Modifier.weight(1f))
                                TextButton(onClick = { d = d.copy(days = d.days.filterIndexed { j, _ -> j != di }) }) { Text("✕", color = MaterialTheme.colorScheme.error) }
                            }
                            dayV.exercises.forEachIndexed { ei, e ->
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(snap.exercise(e.exerciseId).name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                        if (ei > 0) TextButton(onClick = { day(di) { x -> x.copy(exercises = x.exercises.toMutableList().apply { add(ei - 1, removeAt(ei)) }) } }) { Text("↑") }
                                        TextButton(onClick = { day(di) { x -> x.copy(exercises = x.exercises.filterIndexed { j, _ -> j != ei }) } }) { Text("✕", color = MaterialTheme.colorScheme.error) }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        NumField(e.sets.toDouble(), { v -> ex(di, ei) { it.copy(sets = v.toInt()) } }, "Series", Modifier.width(80.dp), decimals = false)
                                        OutlinedTextField(e.reps, { v -> ex(di, ei) { it.copy(reps = v) } }, label = { Text("Reps") }, singleLine = true, modifier = Modifier.width(90.dp))
                                        NumField(e.weight, { v -> ex(di, ei) { it.copy(weight = v) } }, "kg", Modifier.width(80.dp))
                                        Select(e.restSec, REST_OPTIONS, ::restLabel, { v -> ex(di, ei) { it.copy(restSec = v) } })
                                    }
                                }
                            }
                            OutlinedButton(onClick = { pickFor = di }) { Text("＋ Ejercicio") }
                        }
                    }
                }
            }
            item {
                OutlinedButton(onClick = { d = d.copy(days = d.days + RoutineDay("Día ${'A' + d.days.size}")) }, modifier = Modifier.fillMaxWidth()) { Text("＋ Agregar día") }
            }
            if (existing != null) item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { d = d.copy(archived = !d.archived) }) { Text(if (d.archived) "Desarchivar" else "Archivar") }
                    TextButton(onClick = { confirmDelete = true }) { Text("Borrar rutina", color = MaterialTheme.colorScheme.error) }
                }
            }
        }
    }
    pickFor?.let { di ->
        ExercisePickerDialog(repo, onDismiss = { pickFor = null }) { exId ->
            day(di) { it.copy(exercises = it.exercises + RoutineExercise(exerciseId = exId)) }
            pickFor = null
        }
    }
    if (confirmDelete && existing != null) {
        Confirm("Borrar rutina", "Los entrenamientos ya hechos se conservan.", "Borrar", { repo.remove(Kind.ROUTINE, existing.id); onBack() }) { confirmDelete = false }
    }
}
