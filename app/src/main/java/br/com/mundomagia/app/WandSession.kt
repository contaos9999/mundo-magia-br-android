package br.com.mundomagia.app

import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import br.com.mundomagia.domain.ProtectedSessionAuthority
import kotlinx.coroutines.delay

/** While this page is on the screen the wand accepts light, vibration, motion and spells, with nothing to type.
 * Leaving the page ends that use and keeps the connection. */
@Composable
internal fun WandSession(lab: CasterLab, duel: ProtectedSessionAuthority.Grant? = null) {
    val owner = LocalLifecycleOwner.current
    val token = lab.connectionToken
    LaunchedEffect(lab, token, duel, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            // A page action may end the session; it opens again unless a house scene is using it.
            while (true) {
                if (lab.kind != null && !lab.authorized && !lab.sceneRunning) lab.openSession(duel)
                delay(300)
            }
        }
    }
    DisposableEffect(lab, token) { onDispose { lab.revoke() } }
}
