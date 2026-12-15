package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class GlassPalette(
    val isDark: Boolean,
    val glassFill: Color,
    val glassStroke: Color,
    val glassHighlight: Color,
    val glowCyan: Color,
    val glowViolet: Color,
    val success: Color,
    val warning: Color,
    val codeBg: Color
)

val LocalGlassPalette = staticCompositionLocalOf {
    GlassPalette(
        isDark = true,
        glassFill = DarkGlassFill,
        glassStroke = DarkGlassStroke,
        glassHighlight = Color(0x22FFFFFF),
        glowCyan = CyanPulse,
        glowViolet = VioletAurora,
        success = EmeraldSuccess,
        warning = AmberWarning,
        codeBg = Color(0xFF080D1B)
    )
}

private val AhxanDarkColorScheme = darkColorScheme(
    primary = CyanPulse,
    onPrimary = Color(0xFF041322),
    primaryContainer = Color(0xFF103457),
    onPrimaryContainer = CyanBright,
    secondary = VioletAurora,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF2D1D59),
    onSecondaryContainer = Color(0xFFE5DBFF),
    tertiary = IndigoElectric,
    onTertiary = Color.White,
    background = DarkBg,
    onBackground = DarkTextPrimary,
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = DarkTextSecondary,
    outline = Color(0xFF2D3C5E),
    error = RoseError,
    onError = Color.White
)

private val AhxanLightColorScheme = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE0F2FE),
    onPrimaryContainer = Color(0xFF0C4A6E),
    secondary = Color(0xFF7C3AED),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDE9FE),
    onSecondaryContainer = Color(0xFF4C1D95),
    tertiary = IndigoElectric,
    onTertiary = Color.White,
    background = LightBg,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceElevated,
    onSurfaceVariant = LightTextSecondary,
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFE11D48),
    onError = Color.White
)

private val AhxanShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun AhxanAILabTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) AhxanDarkColorScheme else AhxanLightColorScheme
    val glassPalette = if (darkTheme) {
        GlassPalette(
            isDark = true,
            glassFill = DarkGlassFill,
            glassStroke = DarkGlassStroke,
            glassHighlight = Color(0x1FFFFFFF),
            glowCyan = CyanPulse,
            glowViolet = VioletAurora,
            success = EmeraldSuccess,
            warning = AmberWarning,
            codeBg = Color(0xFF070C18)
        )
    } else {
        GlassPalette(
            isDark = false,
            glassFill = LightGlassFill,
            glassStroke = LightGlassStroke,
            glassHighlight = Color(0x88FFFFFF),
            glowCyan = Color(0xFF0284C7),
            glowViolet = Color(0xFF7C3AED),
            success = Color(0xFF059669),
            warning = Color(0xFFD97706),
            codeBg = Color(0xFF0F172A)
        )
    }

    CompositionLocalProvider(LocalGlassPalette provides glassPalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AhxanTypography,
            shapes = AhxanShapes
        ) {
            CompositionLocalProvider(LocalContentColor provides colorScheme.onBackground) {
                content()
            }
        }
    }
}
