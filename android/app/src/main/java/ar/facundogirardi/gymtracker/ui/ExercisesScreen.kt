@file:OptIn(ExperimentalMaterial3Api::class)

package ar.facundogirardi.gymtracker.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ar.facundogirardi.gymtracker.data.Api
import ar.facundogirardi.gymtracker.data.EQUIPMENT_LABELS
import ar.facundogirardi.gymtracker.data.Exercise
import ar.facundogirardi.gymtracker.data.ExerciseData
import ar.facundogirardi.gymtracker.data.Kind
import ar.facundogirardi.gymtracker.data.MUSCLE_LABELS
import ar.facundogirardi.gymtracker.data.Repo
import java.text.Normalizer

private fun norm(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase()

/** Lista filtrable de ejercicios (catálogo + propios). */
@Composable
private fun ExerciseList(exercises: List<Exercise>, modifier: Modifier = Modifier, onClick: (Exercise) -> Unit) {
    var q by remember { mutableStateOf("") }
    var muscle by remember { mutableStateOf("") }
    val muscles = exercises.map { it.muscle }.distinct()
    val list = exercises.filter { (muscle.isEmpty() || it.muscle == muscle) && (q.isBlank() || norm(it.name).contains(norm(q.trim()))) }
    Column(modifier) {
        OutlinedTextField(q, { q = it }, label = { Text("Buscar") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = muscle.isEmpty(), onClick = { muscle = "" }, label = { Text("Todos") })
            muscles.forEach { m -> FilterChip(selected = muscle == m, onClick = { muscle = m }, label = { Text(MUSCLE_LABELS[m] ?: m) }) }
        }
        LazyColumn {
            items(list, key = { it.id }) { e ->
                ListItem(
                    headlineContent = { Text(e.name + if (e.custom) " · propio" else "") },
                    supportingContent = { Text("${MUSCLE_LABELS[e.muscle] ?: e.muscle} · ${EQUIPMENT_LABELS[e.equipment] ?: e.equipment}") },
                    modifier = Modifier.clickableRow { onClick(e) },
                )
                HorizontalDivider()
            }
            if (list.isEmpty()) item { Empty("No hay ejercicios con ese nombre. Podés crearlo en Más › Ejercicios.") }
        }
    }
}

@Composable
fun ExercisePickerDialog(repo: Repo, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val snap by repo.snapshot.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Elegir ejercicio") },
        text = { ExerciseList(snap.exercises, Modifier.heightIn(max = 520.dp)) { onPick(it.id) } },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
fun ExercisesScreen(repo: Repo, api: Api, onBack: () -> Unit) {
    val snap by repo.snapshot.collectAsState()
    var editing by remember { mutableStateOf<Exercise?>(null) }
    var creating by remember { mutableStateOf(false) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Ejercicios") },
            navigationIcon = { TextButton(onClick = onBack) { Text("‹") } },
            actions = { TextButton(onClick = { creating = true }) { Text("＋ Propio") } },
        )
    }) { pad ->
        ExerciseList(snap.exercises, Modifier.padding(pad).padding(horizontal = 16.dp)) { e -> if (e.custom) editing = e }
    }
    if (creating || editing != null) {
        ExerciseForm(api, editing, onDismiss = { creating = false; editing = null }, onSave = { data ->
            repo.save(Kind.EXERCISE, editing?.id ?: Repo.newId(), ExerciseData.serializer(), data)
            creating = false
            editing = null
        }, onDelete = editing?.let { e -> { repo.remove(Kind.EXERCISE, e.id); editing = null } })
    }
}

@Composable
private fun ExerciseForm(api: Api, ex: Exercise?, onDismiss: () -> Unit, onSave: (ExerciseData) -> Unit, onDelete: (() -> Unit)?) {
    val meta = api.savedMeta
    val muscles = meta.muscles.ifEmpty { MUSCLE_LABELS.keys.toList() }
    val equipment = meta.equipment.ifEmpty { EQUIPMENT_LABELS.keys.toList() }
    var name by remember { mutableStateOf(ex?.name.orEmpty()) }
    var muscle by remember { mutableStateOf(ex?.muscle ?: "pecho") }
    var equip by remember { mutableStateOf(ex?.equipment ?: "mancuernas") }
    var notes by remember { mutableStateOf(ex?.notes.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (ex == null) "Nuevo ejercicio" else "Editar ejercicio") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nombre") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Grupo muscular", style = MaterialTheme.typography.labelMedium)
                Select(muscle, muscles, { MUSCLE_LABELS[it] ?: it }, { muscle = it })
                Text("Equipo", style = MaterialTheme.typography.labelMedium)
                Select(equip, equipment, { EQUIPMENT_LABELS[it] ?: it }, { equip = it })
                OutlinedTextField(notes, { notes = it }, label = { Text("Notas") }, modifier = Modifier.fillMaxWidth())
                if (onDelete != null) TextButton(onClick = onDelete, contentPadding = PaddingValues(0.dp)) { Text("Borrar ejercicio", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(ExerciseData(name.trim(), muscle, equip, notes)) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
