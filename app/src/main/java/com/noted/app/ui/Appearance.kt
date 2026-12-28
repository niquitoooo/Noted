package com.noted.app.ui

import android.app.UiModeManager
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.os.Build
import android.view.ContextThemeWrapper
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeMode(val label: String) { System("Sistema"), Light("Claro"), Dark("Oscuro") }

/** [hue] y [chroma] arman la paleta (ver `tonalScheme`); la primera no los usa. */
enum class ThemePalette(val label: String, val hue: Float = 0f, val chroma: Float = 0f) {
    Wallpaper("Fondo de pantalla"),
    Blue("Azul", 280f, 1f),
    Green("Verde", 145f, 1f),
    Purple("Violeta", 308f, 1f),
    Pink("Rosa", 0f, 1f),
    Orange("Naranja", 60f, 1f),
    Gray("Gris");

    companion object {
        /** Los colores del fondo de pantalla existen desde Android 12. */
        val available get() = entries.filter { it != Wallpaper || Build.VERSION.SDK_INT >= Build.VERSION_CODES.S }
    }
}

/** Lo elegido en Ajustes → Apariencia. Es estado de Compose: al cambiarlo se repinta la app. */
object Appearance {
    var mode by mutableStateOf(ThemeMode.System)
        private set
    var palette by mutableStateOf(ThemePalette.available.first())
        private set

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences("noted", Context.MODE_PRIVATE)

    fun load(context: Context) {
        val prefs = prefs(context)
        mode = ThemeMode.entries.firstOrNull { it.name == prefs.getString(MODE, null) } ?: ThemeMode.System
        palette = ThemePalette.available.let { all ->
            all.firstOrNull { it.name == prefs.getString(PALETTE, null) } ?: all.first()
        }
    }

    fun choose(activity: ComponentActivity, mode: ThemeMode) {
        if (mode == this.mode) return
        prefs(activity).edit().putString(MODE, mode.name).apply()
        this.mode = mode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) applyMode(activity) else activity.recreate()
    }

    fun choose(context: Context, palette: ThemePalette) {
        prefs(context).edit().putString(PALETTE, palette.name).apply()
        this.palette = palette
    }

    /**
     * El modo se le pide a Android, no solo a Compose: así lo siguen también los diálogos, las
     * hojas y la pantalla de arranque. Android lo recuerda, pero no viaja en la copia de seguridad.
     */
    fun applyMode(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        context.getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (mode) {
                ThemeMode.System -> UiModeManager.MODE_NIGHT_AUTO
                ThemeMode.Light -> UiModeManager.MODE_NIGHT_NO
                ThemeMode.Dark -> UiModeManager.MODE_NIGHT_YES
            }
        )
    }

    /** Antes de Android 12 el modo se fija en cada pantalla. Va en `attachBaseContext`. */
    fun overrideMode(activity: ContextThemeWrapper, base: Context) {
        load(base)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S || mode == ThemeMode.System) return
        val night = if (mode == ThemeMode.Dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        val current = base.resources.configuration.uiMode
        activity.applyOverrideConfiguration(
            Configuration().apply {
                fontScale = 0f // sin cambios: si no, pisa el tamaño de letra del sistema
                uiMode = (current and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
            }
        )
    }

    private const val MODE = "theme_mode"
    private const val PALETTE = "theme_palette"
}
