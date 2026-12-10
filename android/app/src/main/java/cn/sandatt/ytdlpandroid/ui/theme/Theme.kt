package cn.sandatt.ytdlpandroid.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val LightColors = lightColorScheme(
    primary = Color(0xFF087F72), onPrimary = Color.White,
    primaryContainer = Color(0xFFE2F2EE), onPrimaryContainer = Color(0xFF174D44),
    secondary = Color(0xFF526B66), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE5EFEC), onSecondaryContainer = Color(0xFF17312F),
    background = Color(0xFFF4F7F7), onBackground = Color(0xFF17312F),
    surface = Color.White, onSurface = Color(0xFF17312F),
    surfaceVariant = Color(0xFFE9EFEE), onSurfaceVariant = Color(0xFF687A78),
    surfaceDim = Color(0xFFDFE7E4), surfaceBright = Color.White,
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF4F7F7),
    surfaceContainer = Color(0xFFEEF3F1), surfaceContainerHigh = Color(0xFFE9EFEE),
    surfaceContainerHighest = Color(0xFFE2EAE7),
    surfaceTint = Color(0xFF087F72),
    outline = Color(0xFF8C9E9A), outlineVariant = Color(0xFFDFE7E6),
    error = Color(0xFFB3473D), onError = Color.White,
    errorContainer = Color(0xFFFCE9E5), onErrorContainer = Color(0xFF7C2E26),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF79D1BE), onPrimary = Color(0xFF063D34),
    primaryContainer = Color(0xFF1C3D36), onPrimaryContainer = Color(0xFFC1EADC),
    secondary = Color(0xFFB0C9C1), onSecondary = Color(0xFF243C35),
    secondaryContainer = Color(0xFF30453E), onSecondaryContainer = Color(0xFFDCEAE5),
    background = Color(0xFF131C1A), onBackground = Color(0xFFE2ECE7),
    surface = Color(0xFF1D2925), onSurface = Color(0xFFE2ECE7),
    surfaceVariant = Color(0xFF293832), onSurfaceVariant = Color(0xFFADBEB7),
    surfaceDim = Color(0xFF131C1A), surfaceBright = Color(0xFF35443D),
    surfaceContainerLowest = Color(0xFF0E1714), surfaceContainerLow = Color(0xFF19241F),
    surfaceContainer = Color(0xFF1D2925), surfaceContainerHigh = Color(0xFF293832),
    surfaceContainerHighest = Color(0xFF304139),
    surfaceTint = Color(0xFF79D1BE),
    outline = Color(0xFF73877F), outlineVariant = Color(0xFF35463E),
    error = Color(0xFFFFB4A8), onError = Color(0xFF601E16),
    errorContainer = Color(0xFF532A24), onErrorContainer = Color(0xFFFFDAD4),
)

// The device sans family supplies a CJK face and respects the user's font settings.
private val AppTypography = Typography(
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 38.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 21.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 20.sp),
)

@Composable
fun VideoDownloaderTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, typography = AppTypography, content = content)
}
