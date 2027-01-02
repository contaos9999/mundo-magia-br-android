package br.com.mundomagia.app

import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import java.util.WeakHashMap

/** The page that carries a drawing area. A drawing holds it still from the first touch until the finger leaves. */
internal val LocalPageScroll = staticCompositionLocalOf<ScrollState?> { null }

/** The button at the top names its destination and goes straight there; the back of the phone goes one step at a time. */
internal class PageExit {
    var leave: () -> Unit = {}
    private var direct = false
    fun press(back: () -> Unit) { direct = true; try { back() } finally { direct = false } }
    fun step(one: () -> Unit) = if (direct) leave() else one()
}
internal val LocalPageExit = staticCompositionLocalOf<PageExit?> { null }

/** One step back inside a page. A question that must be answered before leaving, as in a duel, uses BackHandler itself. */
@Composable
internal fun StepBack(enabled: Boolean, onStep: () -> Unit) {
    val exit = LocalPageExit.current
    BackHandler(enabled) { if (exit == null) onStep() else exit.step(onStep) }
}

private val awake = WeakHashMap<View, Int>()

/** A phone that turns its screen off ends the duel, the room and the television. Counted, because two parts of a page may ask at once. */
@Composable
internal fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(view) {
        awake[view] = (awake[view] ?: 0) + 1
        view.keepScreenOn = true
        onDispose {
            val left = (awake[view] ?: 1) - 1
            if (left > 0) awake[view] = left else { awake.remove(view); view.keepScreenOn = false }
        }
    }
}
