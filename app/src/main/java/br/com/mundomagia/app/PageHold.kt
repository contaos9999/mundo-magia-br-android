package br.com.mundomagia.app

import android.view.View
import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import java.util.WeakHashMap

/** The page that carries a drawing area. A drawing holds it still from the first touch until the finger leaves. */
internal val LocalPageScroll = staticCompositionLocalOf<ScrollState?> { null }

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
