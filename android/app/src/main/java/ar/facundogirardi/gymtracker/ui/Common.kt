package ar.facundogirardi.gymtracker.ui

import android.app.DatePickerDialog
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val es = Locale.forLanguageTag("es-AR")
private val dateFmt = DateTimeFormatter.ofPattern("dd/MM/yyyy", es)
private val dayFmt = DateTimeFormatter.ofPattern("EEE dd/MM/yyyy", es)

fun fmtDate(iso: String): String = runCatching { LocalDate.parse(iso.take(10)).format(dateFmt) }.getOrDefault(iso)
fun fmtDay(iso: String): String = runCatching { LocalDate.parse(iso.take(10)).format(dayFmt) }.getOrDefault(iso)

fun fmtNum(v: Double, decimals: Int = 1): String =
    NumberFormat.getNumberInstance(es).apply { maximumFractionDigits = decimals; minimumFractionDigits = 0 }.format(v)

/** Minutos como "1 h 05 min" o "45 min". */
fun fmtDuration(ms: Long): String {
    val min = maxOf(0L, Math.round(ms / 60000.0))
    return if (min >= 60) "${min / 60} h ${(min % 60).toString().padStart(2, '0')} min" else "$min min"
}

/** Segundos como M:SS. */
fun fmtClock(s: Int): String = "${s / 60}:${(maxOf(0, s) % 60).toString().padStart(2, '0')}"

fun today(): String = LocalDate.now().toString()

val REST_OPTIONS = listOf(0, 30, 45, 60, 90, 120, 150, 180, 240, 300)
fun restLabel(s: Int) = if (s == 0) "sin descanso" else fmtClock(s)

fun Modifier.clickableRow(onClick: () -> Unit): Modifier = this.clickable(onClick = onClick)

@Composable
fun Empty(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(32.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * Campo numérico que acepta coma decimal ("82,5") y no pelea con lo que se está tipeando:
 * guarda el texto propio y solo lo reemplaza si el valor cambió desde afuera.
 */
@Composable
fun NumField(
    value: Double,
    onChange: (Double) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    decimals: Boolean = true,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
) {
    fun show(v: Double) = if (v == 0.0) "" else fmtPlain(v)
    var text by remember { mutableStateOf(show(value)) }
    LaunchedEffect(value) { if (parse(text) != value) text = show(value) }
    OutlinedTextField(
        value = text,
        onValueChange = { t ->
            val clean = t.filter { it.isDigit() || it == ',' || it == '.' || it == '-' }
            text = clean
            parse(clean)?.let { v -> onChange(if (decimals) Math.round(v * 100) / 100.0 else Math.round(v).toDouble()) }
        },
        label = { Text(label) },
        singleLine = true,
        textStyle = textStyle.copy(textAlign = TextAlign.Center),
        keyboardOptions = KeyboardOptions(keyboardType = if (decimals) KeyboardType.Decimal else KeyboardType.Number),
        modifier = modifier,
    )
}

private fun parse(t: String): Double? = if (t.isBlank()) 0.0 else t.replace(',', '.').toDoubleOrNull()

/** Número sin separador de miles, con coma decimal: 82.5 → "82,5". */
fun fmtPlain(v: Double): String = if (v == Math.floor(v)) v.toLong().toString() else v.toString().replace('.', ',')

/** Selector simple: botón con el valor actual y un menú. */
@Composable
fun <T> Select(value: T, options: List<T>, label: (T) -> String, onChange: (T) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedButton(onClick = { open = true }) { Text(label(value) + "  ▾") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(label(o)) }, onClick = { open = false; onChange(o) }) }
        }
    }
}

/** Abre el selector de fecha del sistema. */
fun pickDate(ctx: Context, iso: String, onPick: (String) -> Unit) {
    val d = runCatching { LocalDate.parse(iso) }.getOrDefault(LocalDate.now())
    DatePickerDialog(ctx, { _, y, m, day -> onPick(LocalDate.of(y, m + 1, day).toString()) }, d.year, d.monthValue - 1, d.dayOfMonth).show()
}

@Composable
fun Confirm(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
