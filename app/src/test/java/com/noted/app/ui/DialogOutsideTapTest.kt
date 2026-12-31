package com.noted.app.ui

import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import com.noted.app.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.time.Duration

/** Tocar fuera de los diálogos de la barra los cierra sin cambiar nada. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w400dp-h800dp-mdpi")
class DialogOutsideTapTest {

    private var dismissed = 0
    private var changed = 0

    @Test
    fun grillaDeColores() = tapOutside(100..400) {
        ColorGridDialog(highlight = true, onPick = { changed++ }, onDismiss = { dismissed++ })
    }

    @Test
    fun editarLaBarra() = tapOutside(400..700) {
        ArrangeToolbarDialog(ToolbarLayout.DEFAULT, onChange = { changed++ }, onDismiss = { dismissed++ })
    }

    private fun tapOutside(height: IntRange, content: @Composable () -> Unit) {
        val activity = Robolectric.buildActivity(ComponentActivity::class.java)
            .also { it.get().setTheme(R.style.Theme_Noted) }.setup().get()
        activity.setContent { NotedTheme { content() } }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))

        val dialog = ShadowDialog.getLatestDialog()
        val decor = dialog.window!!.decorView
        // La ventana mide lo que el recuadro: arriba y abajo queda lugar para tocar afuera.
        assertTrue("alto: ${decor.height}", decor.height in height)

        val now = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, now, action, decor.width / 2f, -100f, 0)
            dialog.dispatchTouchEvent(event)
            event.recycle()
        }
        assertTrue("no se cerró", dismissed > 0)
        assertEquals(0, changed)
    }
}
