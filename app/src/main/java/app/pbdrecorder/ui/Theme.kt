package app.pbdrecorder.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val Indigo = Color(0xFF3D5AFE)
val Paper = Color(0xFFF6F7FB)

/** TP 1..6 colours: red -> orange -> yellow -> light green -> green -> teal. */
val TpColors = listOf(
    Color(0xFFE53935), Color(0xFFFB8C00), Color(0xFFFDD835),
    Color(0xFF7CB342), Color(0xFF43A047), Color(0xFF00897B),
)
fun tpColor(tp: Int) = TpColors[(tp - 1).coerceIn(0, 5)]
fun tpOnColor(tp: Int) = if (tp == 3) Color(0xFF3E2C00) else Color.White


private val Light = lightColorScheme(
    primary = Indigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE1FF),
    onPrimaryContainer = Color(0xFF001258),
    secondary = Color(0xFFFFA000),
    secondaryContainer = Color(0xFFFFE8B3),
    onSecondaryContainer = Color(0xFF3A2600),
    tertiary = Color(0xFF00897B),
    background = Paper,
    surface = Paper,
    surfaceVariant = Color(0xFFE6E8F2),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFCFCFF),
    surfaceContainer = Color(0xFFF0F1F8),
    surfaceContainerHigh = Color(0xFFEAEBF4),
    error = Color(0xFFD32F2F),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFB9C3FF),
    onPrimary = Color(0xFF00218C),
    primaryContainer = Color(0xFF2A3FBF),
    onPrimaryContainer = Color(0xFFDDE1FF),
    secondary = Color(0xFFFFC94D),
    tertiary = Color(0xFF4DB6AC),
    background = Color(0xFF121318),
    surface = Color(0xFF121318),
    surfaceVariant = Color(0xFF2A2C36),
    surfaceContainerLowest = Color(0xFF1A1B22),
    surfaceContainerLow = Color(0xFF1C1D24),
    surfaceContainer = Color(0xFF202129),
    surfaceContainerHigh = Color(0xFF2A2B33),
    error = Color(0xFFFF8A80),
)

@Composable
fun PbdTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        shapes = Shapes(
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(18.dp),
            large = RoundedCornerShape(24.dp),
        ),
        content = content,
    )
}
