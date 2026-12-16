package me.tewodros.vibecalendaralarm.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = Color(0xFF6750A4),
    secondaryContainer = Color(0xFFE8DEF8),
    background = Color(0xFFFEF7FF),
    surface = Color(0xFFFEF7FF),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFD0BCFF),
    secondaryContainer = Color(0xFF4A4458),
    background = Color(0xFF141218),
    surface = Color(0xFF141218),
)

/** Material 3 theme; uses the wallpaper colours on Android 12+ and follows the system dark mode. */
@Composable
fun AppTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colors, content = content)
}
