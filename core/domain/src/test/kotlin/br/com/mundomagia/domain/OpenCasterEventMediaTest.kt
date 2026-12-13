package br.com.mundomagia.domain

import java.io.File
import org.junit.Test
import kotlin.test.*

class OpenCasterEventMediaTest {
    private fun asset(name: String): OpenCasterMediaPack.Media {
        val member = "zz_spell_assets/957/957/assets/$name"
        val route = checkNotNull(OpenCasterMediaPack.route(member))
        return OpenCasterMediaPack.Media(member, "a".repeat(64), File(name), route.kind, route.subject)
    }
    private fun catalog(vararg items: String) = OpenCasterMediaCatalog(
        OpenCasterMediaPack.Installed("b".repeat(64), items.size + 1, items.map(::asset)),
        mapOf("stupefy" to setOf("Stupefy"), "protego" to setOf("Protego"), "episkey" to setOf("Episkey")))
    @Test fun documentedEventsRouteWithoutSubstitutingCanonicalSound() {
        val c = catalog("tutorial_end_transition.mp4", "payoff_maxlevel.mp4", "stupefy_video_payoff.mp4", "protego_video_payoff.mp4", "episkey_video_payoff.mp4", "sfx_stupefy_cast_01.mp3")
        val expected = mapOf(OpenCasterEventMedia.Event.DUEL_INTRO to "tutorial_end_transition", OpenCasterEventMedia.Event.DUEL_ATTACK to "stupefy",
            OpenCasterEventMedia.Event.DUEL_DEFEND to "protego", OpenCasterEventMedia.Event.DUEL_REST to "episkey",
            OpenCasterEventMedia.Event.DUEL_VICTORY to "payoff_maxlevel", OpenCasterEventMedia.Event.MASTERY to "payoff_maxlevel")
        expected.forEach { (event, stem) ->
            val item = assertNotNull(OpenCasterEventMedia.select(c, event))
            assertEquals(stem, item.subject)
            assertEquals("mp4", item.file.extension)
        }
        assertEquals(1, c.variants("stupefy").size)
    }
    @Test fun optionalEnvironmentAndHouseAssetsRequireExactKnownIdentity() {
        val c = catalog("sfx_wandawake_long.mp3", "sfx_wandmovement_generalloop.mp3", "ui_choose_house_ravenclaw.mp3", "ui_choose_house_unknown.mp3", "spellcasting_mishap_2.mp4", "spellcasting_mishap_1.mp4")
        assertEquals("sfx_wandawake_long", OpenCasterEventMedia.select(c, OpenCasterEventMedia.Event.WAKE)?.subject)
        assertEquals("sfx_wandmovement_generalloop", OpenCasterEventMedia.select(c, OpenCasterEventMedia.Event.MOVEMENT)?.subject)
        assertEquals("ravenclaw", OpenCasterEventMedia.select(c, OpenCasterEventMedia.Event.HOUSE, "ravenclaw")?.subject)
        assertNull(OpenCasterEventMedia.select(c, OpenCasterEventMedia.Event.HOUSE, "unknown"))
        assertEquals("spellcasting_mishap_1", OpenCasterEventMedia.select(c, OpenCasterEventMedia.Event.MISHAP, variant = 0)?.subject)
        assertNull(OpenCasterEventMedia.select(c, OpenCasterEventMedia.Event.MISHAP, variant = 2))
        assertNull(OpenCasterEventMedia.select(c, OpenCasterEventMedia.Event.DUEL_ATTACK))
    }
    @Test fun ambiguousOrMissingAssetDoesNotFallBackToAnotherEvent() {
        val c = catalog("stupefy_video_payoff.mp4", "stupefy-_video_payoff.mp4")
        assertNull(OpenCasterEventMedia.select(c, OpenCasterEventMedia.Event.DUEL_ATTACK))
        assertNull(OpenCasterEventMedia.select(c, OpenCasterEventMedia.Event.DUEL_VICTORY))
    }
    @Test fun cursorRejectsReplayGapsAndNonRoundEvents() {
        val cursor = OpenCasterDuelMediaCursor()
        val attack = OpenCasterEventMedia.Event.DUEL_ATTACK
        assertNull(cursor.round(1, attack, false))
        assertEquals(0, cursor.start()?.serial)
        assertNull(cursor.start())
        assertNull(cursor.round(2, attack, false))
        assertNull(cursor.round(1, OpenCasterEventMedia.Event.DUEL_VICTORY, false))
        assertEquals(1, cursor.round(1, attack, false)?.serial)
        assertNull(cursor.round(1, attack, false))
        assertEquals(2, cursor.round(2, OpenCasterEventMedia.Event.DUEL_DEFEND, false)?.serial)
    }
    @Test fun onlyTerminalFinalizedWinCanCelebrateOnce() {
        val c = OpenCasterDuelMediaCursor()
        c.start()
        assertNull(c.finish(true))
        assertNotNull(c.round(1, OpenCasterEventMedia.Event.DUEL_ATTACK, true))
        assertNull(c.round(2, OpenCasterEventMedia.Event.DUEL_ATTACK, true))
        assertEquals(OpenCasterEventMedia.Event.DUEL_VICTORY, c.finish(true)?.event)
        assertNull(c.finish(true))
        val losing = OpenCasterDuelMediaCursor()
        losing.start(); losing.round(1, OpenCasterEventMedia.Event.DUEL_ATTACK, true)
        assertNull(losing.finish(false)); assertNull(losing.finish(true))
    }
    @Test fun cancellationPreventsLateEventsAndCelebrations() {
        val c = OpenCasterDuelMediaCursor()
        c.start(); c.round(1, OpenCasterEventMedia.Event.DUEL_ATTACK, true); c.cancel()
        assertNull(c.finish(true)); assertNull(c.start()); assertNull(c.round(2, OpenCasterEventMedia.Event.DUEL_ATTACK, true))
    }
}
