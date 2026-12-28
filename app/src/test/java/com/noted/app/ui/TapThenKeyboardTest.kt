package com.noted.app.ui

import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.platform.ComposeView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.noted.app.R
import com.noted.app.data.Note
import com.noted.app.data.NotesRepository
import com.noted.app.ui.rich.RichEditText
import com.noted.app.ui.rich.ShadowNoMagnifier
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/** Al abrirse el teclado, el cursor se queda donde se tocó y a la vista. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// El despachador de Compose es uno por proceso y la prueba anterior lo puede dejar trabado: un paquete
// instrumentado propio (no hace falta que exista) le da a esta un entorno de Robolectric aparte.
@Config(
    sdk = [33], shadows = [ShadowNoMagnifier::class], qualifiers = "w411dp-h914dp-mdpi",
    instrumentedPackages = ["aparte.teclado"],
)
class TapThenKeyboardTest {

    /** Compose avisa los cambios solo en la primera prueba del proceso (su observador queda atado a ese Looper). */
    private fun idle(ms: Long) = repeat((ms / 20).toInt()) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
    }

    private fun <T : View> all(v: View, type: Class<T>): List<T> =
        listOfNotNull(if (type.isInstance(v)) type.cast(v) else null) +
            if (v is ViewGroup) (0 until v.childCount).flatMap { all(v.getChildAt(it), type) } else emptyList()

    @Test
    fun elCursorQuedaDondeSeToco() {
        val repo = NotesRepository.get(ApplicationProvider.getApplicationContext())
        runBlocking { repo.awaitLoaded() }
        val lines = List(18) { "<p>renglon $it</p>" }.joinToString("")
        val note = Note(id = "tap", title = "T", body = "$lines<p><br></p><p>Sistema de entrada</p><hr><p>fin</p>")
        repo.upsert(note)
        val activity = Robolectric.buildActivity(ComponentActivity::class.java)
            .also { it.get().setTheme(R.style.Theme_Noted) }.setup().get()
        val vm = NotesViewModel(ApplicationProvider.getApplicationContext())
        activity.setContent {
            NotedTheme { NoteEditorScreen(vm, note, remember { SnackbarHostState() }, {}, { _, _ -> }, {}) }
        }
        val root = activity.window.decorView
        idle(300)
        repeat(20) { if (all(root, RichEditText::class.java).isEmpty()) { Thread.sleep(100); idle(200) } }
        val field = all(root, RichEditText::class.java).first { "Sistema" in it.text.toString() }
        val offset = field.text.indexOf("Sistema") - 1
        val line = field.layout.getLineForOffset(offset)
        val at = IntArray(2).also { field.getLocationInWindow(it) }
        val x = at[0] + 60f
        val y = at[1] + field.totalPaddingTop + (field.layout.getLineTop(line) + field.layout.getLineBottom(line)) / 2f
        // Lo que ve el teclado al conectarse: con el foco recién puesto, ya es el lugar tocado.
        var atFocus = -1
        val listener = field.onFocusChangeListener
        field.setOnFocusChangeListener { v, focused ->
            if (focused) atFocus = field.selectionEnd
            listener.onFocusChange(v, focused)
        }
        val down = SystemClock.uptimeMillis()
        fun touch(action: Int) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            root.dispatchTouchEvent(event)
            event.recycle()
        }
        touch(MotionEvent.ACTION_DOWN); idle(40); touch(MotionEvent.ACTION_UP); idle(100)
        val compose = all(root, ComposeView::class.java).first()
        for (ime in listOf(100, 250, 400)) {
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, ime))
                .setVisible(WindowInsetsCompat.Type.ime(), true).build()
            ViewCompat.dispatchApplyWindowInsets(compose.getChildAt(0), insets)
            idle(100)
        }
        idle(1000)
        assertEquals(offset, atFocus)
        assertEquals(offset, field.selectionEnd)
        field.getLocationInWindow(at)
        val cursorBottom = at[1] + field.totalPaddingTop + field.layout.getLineBottom(line)
        assertTrue("cursor en $cursorBottom de ${root.height}", cursorBottom <= root.height - 400)
    }
}
