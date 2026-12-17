package ar.facundogirardi.gymtracker.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Mismos colores que la web: naranja de marca y azul para las series de los gráficos.
val Series1Light = Color(0xFF257DE0)
val Series1Dark = Color(0xFF338CED)

private val Light = lightColorScheme(
    primary = Color(0xFFC2410C), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBC9), onPrimaryContainer = Color(0xFF351000),
    secondary = Color(0xFF257DE0), background = Color(0xFFFBF8F6), surface = Color(0xFFFBF8F6),
    surfaceVariant = Color(0xFFF4ECE7), surfaceContainer = Color(0xFFF4ECE7),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFFB923C), onPrimary = Color(0xFF2A1203),
    primaryContainer = Color(0xFF6B2E0E), onPrimaryContainer = Color(0xFFFFDBC9),
    secondary = Color(0xFF338CED), background = Color(0xFF151210), surface = Color(0xFF151210),
    surfaceVariant = Color(0xFF2A2420), surfaceContainer = Color(0xFF1F1B18),
)

@Composable
fun GymTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}

@Composable
fun seriesColor(): Color = if (isSystemInDarkTheme()) Series1Dark else Series1Light
