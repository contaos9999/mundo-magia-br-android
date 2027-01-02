package br.com.mundomagia.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import androidx.core.content.edit
import br.com.mundomagia.domain.AudioSafetyPolicy
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * The soundtrack of each place. A build may carry its own [track] in assets/private_music; without it the places of
 * the castle use a sound synthesised for this app ([raw]) and the inner rooms stay quiet.
 */
internal enum class CastleAmbience(val track: String, val raw: Int?) {
    CASTLE("castelo", R.raw.castle_night),
    DUELS("duelos", R.raw.castle_hall),
    TOWER("livro", R.raw.castle_hall),
    LIBRARY("livro", R.raw.castle_hall),
    COMMON_ROOM("castelo", R.raw.castle_hall),
    DUEL_ROOM("duelos", null),
    SETTINGS("livro", null),
    BOOK("livro", null),
    PROFILE("castelo", null),
    TRAINING("treino", null),
    HOME("casa", null),
    EFFECTS("efeitos", null),
    ADVENTURES("aventuras", null),
    CREATOR("final", null),
}

/** How present the music is: alone in front of the picture, behind an activity, or under a voice. */
internal enum class CastlePresence(val level: Float) { FRONT(.75f), BEHIND(.42f), UNDER_VOICE(.12f) }

internal enum class CastleEffect(val raw: Int, val level: Float) {
    GATE(R.raw.castle_gate, .85f),
    DOOR(R.raw.castle_door, .70f),
}

/**
 * The soundtrack obeys the general sound preference and the volume limit, never starts over music of another app,
 * goes down under any narration or spell, pauses for a call and ends when the app leaves the screen.
 *
 * Opening and closing a sound waits for the media service of the phone, which can take seconds on a slow device.
 * That wait belongs to [files], never to the thread that draws the screen. Each request has its own [Turn]: a
 * sound that gets ready after the person has moved on is closed without being heard.
 */
internal class CastleSound(context: Context, private val ceilingPercent: () -> Int) {
    private val app = context.applicationContext
    private val audio = app.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private val main = Handler(Looper.getMainLooper())
    private class Turn
    @Volatile private var loopTurn: Turn? = null
    @Volatile private var effectTurn: Turn? = null
    private var loop: MediaPlayer? = null
    private var effect: MediaPlayer? = null
    private var held = false
    /** Our own sounds not yet closed, even the ones on their way out: the phone still lists them as playing. */
    private val alive = AtomicInteger()
    private var focus: AudioFocusRequest? = null
    private var volume = 0f
    private var presence = CastlePresence.FRONT
    private var ducked = false
    /** Coming back to a place continues its music instead of starting it over. Only [files] reads and writes it. */
    private val positions = mutableMapOf<String, Int>()
    var playing: CastleAmbience? = null
        private set

    private fun gain(level: Float) = AudioSafetyPolicy.gain(ceilingPercent()) * level
    private fun target() = gain(if (ducked) CastlePresence.UNDER_VOICE.level else presence.level)

    /** The same music goes on without a break when the next place shares it. Null is silence. */
    fun ambience(next: CastleAmbience?, how: CastlePresence = CastlePresence.FRONT) {
        presence = how
        if (next != null && playing?.let { source(it) == source(next) } == true) {
            playing = next
            if (gain(how.level) <= 0f) release() else ramp()
            return
        }
        // Our own music that ends now must not be taken for another app's.
        val own = loopTurn != null || effectTurn != null || alive.get() > 0
        release()
        // Asking for the speaker now would silence the voice that is reading; the music starts when it ends.
        if (how == CastlePresence.UNDER_VOICE) return
        if (next == null || gain(how.level) <= 0f || !own && audio.isMusicActive && othersPlay()) return
        val source = source(next) ?: return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes)
            .setWillPauseWhenDucked(true).setOnAudioFocusChangeListener({ change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_GAIN -> { ducked = false; held = false; runCatching { loop?.start() }; ramp() }
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> { ducked = true; ramp() }
                    AudioManager.AUDIOFOCUS_LOSS -> release()
                    else -> { held = true; runCatching { loop?.pause() } }
                }
            }, main).build()
        if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        focus = request
        playing = next
        val turn = Turn().also { loopTurn = it }
        files.execute {
            if (loopTurn !== turn) return@execute
            val player = open(source)
            val started = player != null && runCatching {
                player.isLooping = true
                player.setVolume(0f, 0f)
                positions[source]?.let(player::seekTo)
                player.start()
            }.isSuccess
            main.post {
                when {
                    loopTurn !== turn -> close(player)
                    !started -> { close(player); release() }
                    else -> { loop = player; if (held) runCatching { player.pause() }; ramp() }
                }
            }
        }
    }

    /** isMusicActive stays true for a moment after any sound ends; the list of players tells who is really playing. */
    private fun othersPlay() = audio.activePlaybackConfigurations.any {
        it.audioAttributes.usage in setOf(AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_GAME)
    }

    private fun source(place: CastleAmbience): String? {
        val track = "private_music/${place.track}.ogg"
        return if (hasTrack(track)) track else place.raw?.toString()
    }
    private val tracks = mutableMapOf<String, Boolean>()
    private fun hasTrack(name: String) = tracks.getOrPut(name) { runCatching { app.assets.openFd(name).close() }.isSuccess }

    fun play(sound: CastleEffect) {
        val volume = gain(sound.level)
        if (volume <= 0f) return
        endEffect()
        val turn = Turn().also { effectTurn = it }
        files.execute {
            if (effectTurn !== turn) return@execute
            val player = open(sound.raw.toString())
            val started = player != null && runCatching {
                player.setVolume(volume, volume)
                player.setOnCompletionListener { main.post { if (effectTurn === turn) endEffect() } }
                player.start()
            }.isSuccess
            main.post {
                when {
                    effectTurn !== turn -> close(player)
                    !started -> { close(player); endEffect() }
                    else -> effect = player
                }
            }
        }
    }

    fun stop() { endEffect(); release() }

    internal val idle get() = loopTurn == null && effectTurn == null && focus == null
    /** The music is really being heard, not only on its way. */
    internal val sounding get() = runCatching { loop?.isPlaying == true }.getOrDefault(false)

    private fun close(player: MediaPlayer?) {
        if (player == null) return
        files.execute { runCatching { player.release() }; alive.decrementAndGet() }
    }

    private fun open(source: String): MediaPlayer? {
        val player = MediaPlayer()
        alive.incrementAndGet()
        return try {
            player.setAudioAttributes(attributes)
            val raw = source.toIntOrNull()
            (if (raw != null) app.resources.openRawResourceFd(raw) else app.assets.openFd(source)).use { player.setDataSource(it) }
            player.prepare()
            player
        } catch (_: Exception) { player.release(); alive.decrementAndGet(); null }
    }

    /** About a second and a half from silence to the front; nothing jumps in loudness. */
    private val step = object : Runnable {
        override fun run() {
            val player = loop ?: return
            val goal = target()
            val pace = maxOf(gain(CastlePresence.FRONT.level) / 25f, .002f)
            volume = if (goal >= volume) minOf(goal, volume + pace) else maxOf(goal, volume - pace * 3f)
            runCatching { player.setVolume(volume, volume) }
            if (volume != goal) main.postDelayed(this, 60L)
        }
    }
    private fun ramp() { main.removeCallbacks(step); step.run() }

    private fun endEffect() { effectTurn = null; close(effect); effect = null }

    private fun release() {
        main.removeCallbacks(step)
        val source = playing?.let(::source)
        loopTurn = null
        loop?.let { player ->
            if (source != null) files.execute { runCatching { positions[source] = player.currentPosition } }
            close(player)
        }
        volume = 0f
        ducked = false
        held = false
        loop = null
        playing = null
        focus?.let { runCatching { audio.abandonAudioFocusRequest(it) } }
        focus = null
    }

    private companion object {
        private val files = Executors.newSingleThreadExecutor { Thread(it, "castle-sound").apply { isDaemon = true } }
    }
}

/** The person's own choice of hearing the castle, apart from narrations and spells. */
internal class CastleSoundChoice(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("castle_sound", Context.MODE_PRIVATE)
    fun on() = prefs.getBoolean("on", true)
    fun save(on: Boolean) = prefs.edit { putBoolean("on", on) }
}
