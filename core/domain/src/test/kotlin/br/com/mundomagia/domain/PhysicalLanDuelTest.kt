package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class PhysicalLanDuelTest {
    private class Player(name: String) {
        var now = 100L
        val authority = ProtectedSessionAuthority { now }
        val context = authority.run { bindProfile(name); securityContext() }
        val parent = authority.issue(context.generation, ProtectedScope.LAN_DUEL, "match-$name", true, true)!!
        val target = protectedActionTarget("duel-wand", name)
        val caster = authority.issueDuelCaster(parent, target, context, true)!!
        val fence = PhysicalLinkFence(authority).apply { check(bind(caster)) }

        fun intent(spell: String): PhysicalGestureIntent {
            val origin = authority.openPhysicalGesture(caster, target, context, 1, "local-model", 1, now)!!
            return authority.completePhysicalGesture(origin, spell, now)!!
        }
    }

    @Test fun twoParticipantsKeepTheirOwnOriginAndDispatchOnce() {
        val first = Player("first")
        val second = Player("second")
        val attack = first.intent("stupefy")
        val defence = second.intent("protego")
        val moves = mutableListOf<DuelMove>()
        val submit: (DuelMove, () -> Boolean) -> Boolean = { move, live -> live() && moves.add(move) }
        assertFalse(first.authority.submitDuelGesture(first.parent, defence, submit))
        assertFalse(first.authority.submitDuelGesture(second.parent, attack, submit))
        assertTrue(first.authority.submitDuelGesture(first.parent, attack, submit))
        assertFalse(first.authority.submitDuelGesture(first.parent, attack, submit))
        assertTrue(second.authority.submitDuelGesture(second.parent, defence, submit))
        assertEquals(listOf(DuelMove.ATTACK, DuelMove.DEFEND), moves)
    }

    @Test fun disconnectAndRevocationInvalidatePendingMotionOnlyForAffectedPlayer() {
        val first = Player("first")
        val second = Player("second")
        var queued: (() -> Boolean)? = null
        assertTrue(first.authority.submitDuelGesture(first.parent, first.intent("episkey")) { move, live ->
            assertEquals(DuelMove.REST, move)
            queued = live
            true
        })
        val abandoned = first.intent("protego")
        first.fence.lose()
        assertFalse(queued!!())
        assertTrue(first.authority.allows(first.parent, ProtectedScope.LAN_DUEL, "match-first"))
        assertFalse(first.authority.submitDuelGesture(first.parent, abandoned) { _, _ -> error("stale dispatch") })
        assertTrue(second.authority.submitDuelGesture(second.parent, second.intent("protego")) { _, live -> live() })
        val next = second.intent("episkey")
        second.authority.revoke(second.parent)
        assertFalse(second.authority.submitDuelGesture(second.parent, next) { _, _ -> error("revoked dispatch") })
    }

    @Test fun unknownMovesExpiredIntentsAndProfileChangesFailClosed() {
        val player = Player("profile")
        val reject: (DuelMove, () -> Boolean) -> Boolean = { _, _ -> error("invalid gesture dispatched") }
        assertNull(player.authority.issueDuelCaster(player.parent, player.target, player.context, true))
        assertFalse(player.authority.submitDuelGesture(player.parent, player.intent("lumos"), reject))
        val expired = player.intent("episkey")
        player.now += 5000
        assertFalse(player.authority.submitDuelGesture(player.parent, expired, reject))
        val stale = player.intent("stupefy")
        player.authority.bindProfile("changed")
        assertFalse(player.authority.submitDuelGesture(player.parent, stale, reject))
    }
}
