@file:OptIn(ExperimentalMaterial3Api::class)

package ar.facundogirardi.gymtracker.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import ar.facundogirardi.gymtracker.data.Api
import ar.facundogirardi.gymtracker.data.DEFAULT_MEASURES
import ar.facundogirardi.gymtracker.data.Kind
import ar.facundogirardi.gymtracker.data.MeasurementData
import ar.facundogirardi.gymtracker.data.Rec
import ar.facundogirardi.gymtracker.data.Repo

@Composable
fun MeasurementsScreen(repo: Repo, api: Api, onBack: () -> Unit) {
    val snap by repo.snapshot.collectAsState()
    val types = api.savedMeta.measureTypes.ifEmpty { DEFAULT_MEASURES }
    val withData = types.filter { t -> snap.measurements.any { (it.data.values[t.key] ?: 0.0) > 0 } }
    var sel by remember { mutableStateOf(withData.firstOrNull()?.key ?: "peso") }
    var editing by remember { mutableStateOf<Rec<MeasurementData>?>(null) }
    val type = types.firstOrNull { it.key == sel } ?: types.first()

    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Medidas") },
            navigationIcon = { TextButton(onClick = onBack) { Text("‹") } },
            actions = {
                TextButton(onClick = {
                    // Si ya hay medidas de hoy, se editan esas.
                    editing = snap.measurements.firstOrNull { it.data.date == today() } ?: Rec(Repo.newId(), 0, MeasurementData(date = today()))
                }) { Text("＋ Cargar") }
            },
        )
    }) { pad ->
        LazyColumn(Modifier.padding(pad), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (snap.measurements.isEmpty()) item { Empty("Registrá tu peso y medidas para ver cómo cambian con el entrenamiento.") }
            if (withData.isNotEmpty()) {
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        withData.forEach { t -> FilterChip(selected = sel == t.key, onClick = { sel = t.key }, label = { Text(t.label) }) }
                    }
                }
                item {
                    val pts = snap.measurements.asReversed().mapNotNull { m -> m.data.values[sel]?.takeIf { it > 0 }?.let { m.data.date to it } }
                    Card(Modifier.fillMaxWidth()) {
                        if (pts.size >= 2) LineChart(pts, bars = false, unit = type.unit, modifier = Modifier.fillMaxWidth().height(200.dp).padding(16.dp))
                        else Text("Cargá al menos dos veces para ver la evolución.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            items(snap.measurements, key = { it.id }) { m ->
                Card(Modifier.fillMaxWidth().clickableRow { editing = m }) {
                    Column(Modifier.padding(14.dp)) {
                        Text(fmtDay(m.data.date), style = MaterialTheme.typography.titleSmall)
                        Text(
                            types.filter { (m.data.values[it.key] ?: 0.0) > 0 }.joinToString(" · ") { "${it.label}: ${fmtNum(m.data.values[it.key] ?: 0.0)} ${it.unit}" },
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
    editing?.let { e ->
        MeasureDialog(e, types, exists = snap.measurements.any { it.id == e.id }, onDismiss = { editing = null }, onSave = { d ->
            repo.save(Kind.MEASUREMENT, e.id, MeasurementData.serializer(), d)
            editing = null
        }, onDelete = { repo.remove(Kind.MEASUREMENT, e.id); editing = null })
    }
}

@Composable
private fun MeasureDialog(
    rec: Rec<MeasurementData>,
    types: List<ar.facundogirardi.gymtracker.data.MeasureType>,
    exists: Boolean,
    onDismiss: () -> Unit,
    onSave: (MeasurementData) -> Unit,
    onDelete: () -> Unit,
) {
    val ctx = LocalContext.current
    var d by remember { mutableStateOf(rec.data) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Medidas") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pickDate(ctx, d.date) { d = d.copy(date = it) } }) { Text("Fecha: ${fmtDate(d.date)}") }
                types.forEach { t ->
                    NumField(d.values[t.key] ?: 0.0, { v -> d = d.copy(values = d.values + (t.key to v)) }, "${t.label} (${t.unit})", Modifier.fillMaxWidth())
                }
                OutlinedTextField(d.notes, { d = d.copy(notes = it) }, label = { Text("Notas") }, modifier = Modifier.fillMaxWidth())
                if (exists) TextButton(onClick = onDelete, contentPadding = PaddingValues(0.dp)) { Text("Borrar", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            val clean = d.copy(values = d.values.filterValues { it > 0 })
            TextButton(enabled = clean.values.isNotEmpty(), onClick = { onSave(clean) }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
