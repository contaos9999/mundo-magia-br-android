package br.com.mundomagia.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HomeWordsTest {
    @Test fun ownDevicesAreRecognizedByTheNameTheyAnnounce() {
        assertEquals(NearbyKind.WAND, NearbyDevices.kind("MCW-12AB"))
        assertEquals(NearbyKind.BOX, NearbyDevices.kind("MCB-12AB"))
        for (other in listOf(null, "MCWATCH", "Fone MCW-1", "TV da sala")) assertEquals(NearbyKind.OTHER, NearbyDevices.kind(other))
    }

    @Test fun aNameThatArrivesLaterReplacesSilenceAndIsNeverLost() {
        assertNull(NearbyDevices.name("  \u0000 "))
        assertEquals("MCW-1", NearbyDevices.better(null, "MCW-1\u0000"))
        assertEquals("MCW-1", NearbyDevices.better("MCW-1", null))
        assertEquals("MCW-1234", NearbyDevices.better("MCW-1234", "MCW-1"))
        assertEquals("MCW-1234", NearbyDevices.better("MCW-1", "MCW-1234"))
        assertEquals(80, NearbyDevices.name("a".repeat(200))!!.length)
    }

    @Test fun signalAndBatteryNeverInventAReading() {
        assertEquals(listOf(0, 0, 1, 2, 3, 4), listOf(null, 127, -95, -75, -65, -40).map(NearbyDevices::signalBars))
        assertEquals("Bateria ainda não medida", NearbyDevices.batteryWords(null))
        assertEquals("Bateria ainda não medida", NearbyDevices.batteryWords(101))
        assertEquals("Bateria no fim. Hora de carregar.", NearbyDevices.batteryWords(15))
        assertEquals("Bateria boa.", NearbyDevices.batteryWords(41))
    }

    @Test fun oneSentenceTellsTheWholeScene() {
        val steps = listOf(ResidentialStep("light.luz_da_sala", true), ResidentialStep("media_player.tv", false))
        assertEquals("Com o feitiço Lumos, esta cena vai acender “luz da sala” e desligar “tv”. Vale das 08:00 às 22:00. Um adulto confirma antes.",
            HomeSentences.scene(steps, "Lumos", "08:00", "22:00"))
        assertEquals("Esta cena ainda não faz nada.", HomeSentences.scene(emptyList(), null, "08:00", "22:00"))
        assertEquals("luz 23/1", HomeSentences.deviceName("123/1"))
        assertEquals("luz 9abc", HomeSentences.deviceName("01234567-89ab-cdef-0123-456789ab9abc"))
        assertEquals("19:05", HomeSentences.clock(1145))
    }

    @Test fun oneSentenceTellsTheWholeSchedule() {
        val step = ResidentialStep("light.quarto", false)
        assertEquals("Vou apagar “quarto” às 19:00: todos os dias. Dura até sete dias.", HomeSentences.schedule(step, "19:00", (1..7).toSet()))
        assertEquals("Vou apagar “quarto” às 19:00: segunda e domingo. Dura até sete dias.", HomeSentences.schedule(step, "19:00", setOf(7, 1)))
        assertEquals("Escolha pelo menos um dia.", HomeSentences.schedule(step, "19:00", emptySet()))
    }

    @Test fun theTrafficLightIsOnlyGreenAfterATrustedAnswer() {
        assertEquals(HomeHealth.RED, HomeHealth.of(false, true))
        assertEquals(HomeHealth.YELLOW, HomeHealth.of(true, false))
        assertEquals(HomeHealth.GREEN, HomeHealth.of(true, true))
    }
}
