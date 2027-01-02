package br.com.mundomagia.app

import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView

/**
 * A silent film drawn in the same layer as the rest of the screen. The whole picture always fits: VideoView
 * keeps its own window behind the app, and there a large film could show only one corner.
 */
internal class FilmView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var path: String? = null
    private var onReady: (MediaPlayer) -> Unit = {}
    private var onPicture: () -> Unit = {}
    private var onEnd: () -> Unit = {}
    private var onFail: () -> Unit = {}

    init { surfaceTextureListener = this; isOpaque = false }

    fun open(path: String, onReady: (MediaPlayer) -> Unit, onPicture: () -> Unit, onEnd: () -> Unit, onFail: () -> Unit) {
        this.path = path; this.onReady = onReady; this.onPicture = onPicture; this.onEnd = onEnd; this.onFail = onFail
        surfaceTexture?.let(::prepare)
    }

    private fun prepare(texture: SurfaceTexture) {
        val source = path ?: return
        if (player != null) return
        val film = MediaPlayer()
        player = film
        try {
            film.setDataSource(source)
            film.setSurface(Surface(texture).also { surface = it })
            film.setOnVideoSizeChangedListener { _, _, _ -> fit() }
            film.setOnInfoListener { _, what, _ -> if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) onPicture(); false }
            film.setOnPreparedListener { if (player === film) { fit(); onReady(film) } }
            film.setOnCompletionListener { if (player === film) onEnd() }
            film.setOnErrorListener { _, _, _ -> if (player === film) onFail(); true }
            film.prepareAsync()
        } catch (_: Exception) { onFail() }
    }

    /** The whole film, centred, without stretching. */
    private fun fit() {
        val film = player ?: return
        if (film.videoWidth <= 0 || film.videoHeight <= 0 || width <= 0 || height <= 0) return
        val scale = minOf(width / film.videoWidth.toFloat(), height / film.videoHeight.toFloat())
        setTransform(Matrix().apply { setScale(film.videoWidth * scale / width, film.videoHeight * scale / height, width / 2f, height / 2f) })
    }

    fun start() { player?.start() }

    fun stop() {
        path = null
        val film = player ?: return
        player = null
        runCatching { film.release() }
        surface?.release(); surface = null
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, w: Int, h: Int) = prepare(texture)
    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, w: Int, h: Int) = fit()
    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean { val fail = player != null; stop(); if (fail) onFail(); return true }
}
