package br.com.mundomagia.app

import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/** The gates open once each time the app starts, never again while it stays open. */
internal object CastleGate { var passed = false }

/** Before the castle: the closed gates and one button. With motion, the gates open and the camera walks to the door. */
@Composable
internal fun CastleArrival(motion: Boolean, onGate: () -> Unit, onEntered: () -> Unit) {
    var walking by remember { mutableStateOf(false) }
    var filming by remember { mutableStateOf(false) }
    // The next picture is made ready while this one is on screen.
    castlePicture(R.drawable.castle_menu)
    Box(Modifier.fillMaxSize().background(CastleNight)) {
        if (walking) CastleWalk(Modifier.matchParentSize(), onPicture = { filming = true }, onEnd = onEntered)
        if (!filming) CastlePicture(R.drawable.castle_gate, Modifier.matchParentSize(), motion) { gateLife(it) }
        if (!walking) {
            CastlePage(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 14.dp, vertical = 18.dp), above = { CastleTitle("Mundo Magia BR") }) {
                CastleLine("O castelo espera por você.")
                CastleGoldButton("Entrar no castelo") { if (motion) { walking = true; onGate() } else onEntered() }
            }
        } else Box(
            // Anyone in a hurry touches the picture and is already inside.
            Modifier.matchParentSize().clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Pular a entrada", onClick = onEntered),
        )
    }
}

/** The walk is a short silent film. If the phone cannot show it, the person simply enters. */
@Composable
private fun CastleWalk(modifier: Modifier, onPicture: () -> Unit, onEnd: () -> Unit) {
    AndroidView(modifier = modifier.fillMaxWidth(), factory = { context ->
        TextureView(context).apply {
            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            var ended = false
            val end = Runnable { if (!ended) { ended = true; onEnd() } }
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                private var player: MediaPlayer? = null
                private var surface: Surface? = null
                private fun crop() {
                    val film = player ?: return
                    if (film.videoWidth <= 0 || width <= 0) return
                    val scale = maxOf(width / film.videoWidth.toFloat(), height / film.videoHeight.toFloat())
                    setTransform(Matrix().apply {
                        setScale(film.videoWidth * scale / width, film.videoHeight * scale / height, width / 2f, height / 2f)
                    })
                }
                override fun onSurfaceTextureAvailable(texture: SurfaceTexture, w: Int, h: Int) {
                    try {
                        val target = Surface(texture)
                        surface = target
                        val film = MediaPlayer()
                        player = film
                        context.resources.openRawResourceFd(R.raw.castle_walk).use { film.setDataSource(it) }
                        film.setSurface(target)
                        film.setOnInfoListener { _, what, _ ->
                            if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) onPicture()
                            false
                        }
                        film.setOnPreparedListener { crop(); it.start() }
                        film.setOnCompletionListener { end.run() }
                        film.setOnErrorListener { _, _, _ -> end.run(); true }
                        film.prepareAsync()
                    } catch (_: Exception) { end.run() }
                }
                override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, w: Int, h: Int) = crop()
                override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                    // Leaving the screen in the middle of the walk also means having entered.
                    removeCallbacks(end)
                    player?.let { runCatching { it.release() } }; player = null
                    surface?.release(); surface = null
                    return true
                }
            }
            postDelayed(end, WALK_LIMIT_MS)
        }
    })
}

private const val WALK_LIMIT_MS = 7_000L
