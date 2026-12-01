package com.campusmate.ai.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Blue = Color(0xFF1F6BF2)
val BlueDark = Color(0xFF0B3FB3)
val BlueSoft = Color(0xFFE7EFFF)
val Bg = Color(0xFFF3F5FF)
val Ink = Color(0xFF16213E)
val Muted = Color(0xFF6B7690)
val Green = Color(0xFF1FB57A)
val GreenSoft = Color(0xFFDDF6EA)
val Orange = Color(0xFFF59A1B)
val OrangeSoft = Color(0xFFFFF0D9)
val Red = Color(0xFFE5484D)
val Purple = Color(0xFF7B4DFF)
val PurpleSoft = Color(0xFFEBE4FF)

val PrimaryGradient = Brush.horizontalGradient(listOf(Color(0xFF2F80FF), Color(0xFF1558E0)))
val BgGradient = Brush.verticalGradient(listOf(Color(0xFFEAF0FF), Color(0xFFF6F3FF), Color(0xFFF3F5FF)))

private val Light = lightColorScheme(
    primary = Blue, onPrimary = Color.White, secondary = Purple, background = Bg, surface = Color.White,
    onSurface = Ink, onBackground = Ink, surfaceVariant = BlueSoft, error = Red,
)
private val Dark = darkColorScheme(
    primary = Color(0xFF6EA2FF), secondary = Color(0xFFB39BFF), background = Color(0xFF0E1424),
    surface = Color(0xFF172033), onSurface = Color(0xFFE8EDFF), onBackground = Color(0xFFE8EDFF),
    surfaceVariant = Color(0xFF223052), error = Red,
)

@Composable
fun CampusMateTheme(dark: Boolean = false, content: @Composable () -> Unit) {
    val base = Typography()
    // Very large system font sizes break fixed-size cards and the bottom bar; allow up to 1.1x.
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, fontScale = d.fontScale.coerceAtMost(1.1f))) {
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        typography = base.copy(
            titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
            titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
            bodyMedium = TextStyle(fontSize = 14.sp),
            labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
        ),
        content = content,
    )
    }
}
