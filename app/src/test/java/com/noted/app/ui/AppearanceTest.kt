package com.noted.app.ui

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.noted.app.AboutActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class AppearanceTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Test
    fun `las paletas se leen bien en claro y en oscuro`() {
        for (palette in ThemePalette.entries.drop(1)) for (dark in listOf(false, true)) {
            val c = tonalScheme(palette.hue, palette.chroma, dark)
            for ((name, text, back) in listOf(
                Triple("primary", c.onPrimary, c.primary),
                Triple("primaryContainer", c.onPrimaryContainer, c.primaryContainer),
                Triple("secondaryContainer", c.onSecondaryContainer, c.secondaryContainer),
                Triple("background", c.onBackground, c.background),
                Triple("variant", c.onSurfaceVariant, c.surfaceContainerHighest),
                Triple("título", c.primary, c.background),
            )) assertTrue("$palette dark=$dark $name ${contrast(text, back)}", contrast(text, back) >= 4.5f)
        }
    }

    // Antes de Android 12 el modo se fija pantalla por pantalla.
    @Test
    @Config(sdk = [26])
    fun `en Android viejo cada pantalla toma el modo elegido`() {
        for ((mode, night) in listOf(
            ThemeMode.Dark to Configuration.UI_MODE_NIGHT_YES,
            ThemeMode.Light to Configuration.UI_MODE_NIGHT_NO,
        )) {
            context.getSharedPreferences("noted", Context.MODE_PRIVATE).edit().putString("theme_mode", mode.name).commit()
            val config = Robolectric.buildActivity(AboutActivity::class.java).setup().get().resources.configuration
            assertEquals(night, config.uiMode and Configuration.UI_MODE_NIGHT_MASK)
            assertEquals(1f, config.fontScale)
        }
    }

    @Test
    fun `lo elegido queda guardado y un valor desconocido vuelve al de siempre`() {
        Appearance.choose(context, ThemePalette.Green)
        Appearance.load(context)
        assertEquals(ThemePalette.Green, Appearance.palette)
        context.getSharedPreferences("noted", Context.MODE_PRIVATE).edit().clear().putString("theme_palette", "Otra").commit()
        Appearance.load(context)
        assertEquals(ThemePalette.available.first(), Appearance.palette)
    }

    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }
}
