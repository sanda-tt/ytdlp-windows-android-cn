package cn.sandatt.ytdlpandroid.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF5B5BD6),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4E2FF),
    onPrimaryContainer = Color(0xFF191762),
    secondary = Color(0xFF006E65),
    secondaryContainer = Color(0xFFB5F0E5),
    surface = Color(0xFFFBF8FF),
    surfaceVariant = Color(0xFFE8E7F1),
    background = Color(0xFFFBF8FF),
    error = Color(0xFFBA1A1A),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFC3C1FF),
    onPrimary = Color(0xFF292779),
    primaryContainer = Color(0xFF434394),
    secondary = Color(0xFF95D8CC),
    surface = Color(0xFF12121B),
    background = Color(0xFF12121B),
)

@Composable
fun VideoDownloaderTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = LightColors, content = content)
}
