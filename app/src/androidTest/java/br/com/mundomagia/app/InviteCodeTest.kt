package br.com.mundomagia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.security.SecureRandom
import java.util.Random
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class InviteCodeTest {
    private fun realInvite(): String {
        val invites = LinkedBlockingQueue<String>()
        val host = LanDuelLink(0, { true }, {}, {})
        try {
            host.host("127.0.0.1", 0, { it.isLoopbackAddress }, { invites.offer(it) })
            return checkNotNull(invites.poll(12, TimeUnit.SECONDS))
        } finally { host.stop() }
    }

    /** A camera picture of the code: size in pixels, turned, unevenly lit and with sensor noise. */
    private fun picture(text: String, module: Double, angle: Double, width: Int = 1600, height: Int = 1200, stride: Int = 1664): ByteArray {
        val matrix = checkNotNull(inviteMatrix(text))
        val noise = Random(7)
        val c = cos(Math.toRadians(angle)); val s = sin(Math.toRadians(angle))
        return ByteArray(stride * height).also { out ->
            for (y in 0 until height) for (x in 0 until width) {
                val dx = x - width / 2.0; val dy = y - height / 2.0
                val mx = Math.floor((dx * c + dy * s) / module + matrix.width / 2.0).toInt()
                val my = Math.floor((-dx * s + dy * c) / module + matrix.height / 2.0).toInt()
                val inside = mx in 0 until matrix.width && my in 0 until matrix.height
                val light = if (inside) (if (matrix[mx, my]) 45 else 205) else 110
                out[y * stride + x] = (light + 30 * x / width + noise.nextGaussian() * 8).toInt().coerceIn(0, 255).toByte()
            }
        }
    }

    @Test fun aRealInviteIsReadStraightTiltedAndSmall() {
        val invite = realInvite()
        assertNotNull(LanDuelInvite.parse(invite, true))
        for ((module, angle) in listOf(8.0 to 0.0, 6.0 to 12.0, 4.5 to 90.0, 6.0 to 187.0))
            assertEquals("Código não lido com $module pixels e $angle graus", invite, readInvite(picture(invite, module, angle), 1664, 1600, 1200))
    }

    /** Fixed codes that the reader misses in one direction. A real invite changes every time and rarely shows this. */
    @Test fun codesThatConfuseTheReaderInOneDirectionAreStillRead() {
        for ((seed, module, angle) in listOf(Triple(51L, 4.5, 90.0), Triple(77L, 8.0, 0.0), Triple(101L, 6.0, 12.0))) {
            val text = "MMB-LAN3|" + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(410).also(Random(seed)::nextBytes))
            assertEquals("Código $seed com $module pixels e $angle graus", text, readInvite(picture(text, module, angle), 1664, 1600, 1200))
        }
    }

    @Test fun nothingIsReadWithoutACodeAndOtherCodesAreNotInvites() {
        assertNull(readInvite(ByteArray(1664 * 1200).also(SecureRandom()::nextBytes), 1664, 1600, 1200))
        val other = "https://example.com/" + "a".repeat(120)
        assertEquals(other, readInvite(picture(other, 8.0, 0.0), 1664, 1600, 1200))
        assertNull(LanDuelInvite.parse(other))
        assertNull(inviteMatrix("a".repeat(5000)))
    }
}
