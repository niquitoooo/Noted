package com.noted.app.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/*
 * Material You 3:
 *  - En Android 12+ se usa, de entrada, la paleta dinámica del fondo de pantalla.
 *  - En Ajustes se puede elegir una fija, armada desde un matiz (antes de Android 12, «Azul»
 *    es la de entrada).
 *  - Formas redondeadas y roles M3 (surfaceContainer, inverseSurface, etc.).
 */

private val NotedShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/** Un color por su tono (0 negro, 100 blanco), matiz e intensidad, en CIELAB. */
private fun tone(tone: Int, hue: Float, chroma: Float): Color {
    val angle = Math.toRadians(hue.toDouble())
    return Color(
        tone.toFloat(), (chroma * cos(angle)).toFloat(), (chroma * sin(angle)).toFloat(),
        colorSpace = ColorSpaces.CieLab
    ).convert(ColorSpaces.Srgb)
}

/**
 * Una paleta completa a partir de un matiz, con los tonos de Material 3: el contraste sale de la
 * diferencia de tono, así que vale para cualquier matiz. [strength] en 0 da grises.
 */
internal fun tonalScheme(hue: Float, strength: Float, dark: Boolean): ColorScheme {
    fun p(light: Int, night: Int) = tone(if (dark) night else light, hue, 40f * strength)
    fun s(light: Int, night: Int) = tone(if (dark) night else light, hue, 14f * strength)
    fun t(light: Int, night: Int) = tone(if (dark) night else light, hue + 60f, 22f * strength)
    fun n(light: Int, night: Int) = tone(if (dark) night else light, hue, 3f * strength)
    fun v(light: Int, night: Int) = tone(if (dark) night else light, hue, 7f * strength)
    return (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p(40, 80), onPrimary = p(100, 20),
        primaryContainer = p(90, 30), onPrimaryContainer = p(10, 90), inversePrimary = p(80, 40),
        secondary = s(40, 80), onSecondary = s(100, 20),
        secondaryContainer = s(90, 30), onSecondaryContainer = s(10, 90),
        tertiary = t(40, 80), onTertiary = t(100, 20),
        tertiaryContainer = t(90, 30), onTertiaryContainer = t(10, 90),
        background = n(98, 6), onBackground = n(10, 90), surface = n(98, 6), onSurface = n(10, 90),
        surfaceVariant = v(90, 30), onSurfaceVariant = v(30, 80), surfaceTint = p(40, 80),
        inverseSurface = n(20, 90), inverseOnSurface = n(95, 20),
        surfaceDim = n(87, 6), surfaceBright = n(98, 24),
        surfaceContainerLowest = n(100, 4), surfaceContainerLow = n(96, 10), surfaceContainer = n(94, 12),
        surfaceContainerHigh = n(92, 17), surfaceContainerHighest = n(90, 22),
        outline = v(50, 60), outlineVariant = v(80, 30)
    )
}

/** Los colores de una paleta en el modo actual. */
@Composable
fun paletteScheme(palette: ThemePalette): ColorScheme {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    return if (palette == ThemePalette.Wallpaper && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        remember(palette, dark) { tonalScheme(palette.hue, palette.chroma, dark) }
    }
}

/** El tema elegido en Ajustes. El modo claro u oscuro llega por la configuración ([Appearance]). */
@Composable
fun NotedTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = paletteScheme(Appearance.palette),
        shapes = NotedShapes,
        content = content
    )
}
