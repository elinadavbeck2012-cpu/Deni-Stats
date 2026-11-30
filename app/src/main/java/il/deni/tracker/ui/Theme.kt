package il.deni.tracker.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

private val Red = Color(0xFFC8102E)

private val Light = lightColorScheme(
    primary = Red, onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDAD9), onPrimaryContainer = Color(0xFF410006),
    secondary = Color(0xFF1B1B1F), tertiary = Color(0xFF1B7F3B),
)
private val Dark = darkColorScheme(
    primary = Color(0xFFFF8A93), onPrimary = Color(0xFF680013),
    primaryContainer = Color(0xFF93001F), onPrimaryContainer = Color(0xFFFFDAD9),
    secondary = Color(0xFFE3E2E6), tertiary = Color(0xFF6FDC8C),
)

val OnCourtGreen = Color(0xFF1B8A3E)
val BenchGrey = Color(0xFF6B6F76)
val EjectedRed = Color(0xFFB3261E)
val WinGreen = Color(0xFF1B8A3E)
val LossRed = Color(0xFFB3261E)

/** Hebrew UI: the whole tree is forced to RTL (dark mode follows the system). */
@Composable
fun DeniTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface(color = MaterialTheme.colorScheme.background) { content() }
        }
    }
}
