package br.com.mundomagia.app

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.*
import java.io.FileNotFoundException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import okhttp3.tls.HandshakeCertificates
import org.junit.Assert.*
import org.junit.Assume.assumeNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeAssistantIntegrationTest {
    @Test fun realHomeAssistantRestrictsDiscoveryAndVerifiesAuthenticatedLightReadback() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val root = try {
            assets.open("mmb-ha-ci.pem").use { CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate }
        } catch (_: FileNotFoundException) { null }
        assumeNotNull(root)
        val cert = checkNotNull(root)
        val credential = assets.open("mmb-ha-ci-token.txt").bufferedReader().use { it.readText().trim().toCharArray() }
        val tls = HandshakeCertificates.Builder().addTrustedCertificate(cert).build().sslSocketFactory()
        val base = "https://10.0.2.2:8444"
        val target = checkNotNull(HomeEndpoint.parse(base, "light.mmb_fixture_light"))
        val other = checkNotNull(HomeEndpoint.parse(base, "light.mmb_other_light"))
        val missing = checkNotNull(HomeEndpoint.parse(base, "light.mmb_missing"))
        val transport = HomeAssistantTransport(credential, { true }, tls)
        val invalid = "invalid-ci-token".toCharArray()
        val authority=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        try {
            val end = SystemClock.elapsedRealtime() + 10_000
            while (transport.read(target) != "off" && SystemClock.elapsedRealtime() < end) SystemClock.sleep(200)
            assertEquals("off", transport.read(target))
            assertEquals("off", transport.read(other))
            assertEquals(mapOf(target.entity to "off"), transport.readAllowlist(base, setOf(target.entity, missing.entity)))
            assertNull(transport.read(missing))
            assertNull(HomeAssistantTransport(invalid, { true }, tls).read(target))
            assertNull(HomeAssistantTransport(credential) { true }.read(target))
            assertNull(HomeAssistantTransport(credential, { true }, tls).read(
                checkNotNull(HomeEndpoint.parse("https://10.0.2.2:8445", target.entity))
            ))
            assertEquals(HomeResult.BLOCKED, ExplicitHomeAction.execute(
                target, HomeOperation.TURN_ON, authority, null, transport,
            ).result)
            assertEquals("off", transport.read(target))

            for ((operation, expected) in listOf(HomeOperation.TURN_ON to "on", HomeOperation.TURN_OFF to "off")) {
                val bound=protectedActionTarget(target.base,target.entity,operation.name)
                val grant=checkNotNull(authority.issue(authority.generation(),ProtectedScope.HOME_ASSISTANT_POWER,bound,true,true))
                val permitted={authority.allows(grant,ProtectedScope.HOME_ASSISTANT_POWER,bound)}
                val result = try {
                    ExplicitHomeAction.execute(target,operation,authority,grant,HomeAssistantTransport(credential,permitted,tls))
                } finally { authority.revoke(grant) }
                assertTrue(result.result in setOf(HomeResult.CONFIRMED, HomeResult.REQUESTED_UNCONFIRMED))
                if (result.result == HomeResult.CONFIRMED) assertEquals(expected, result.state)
                val deadline = SystemClock.elapsedRealtime() + 5000
                while (transport.read(target) != expected && SystemClock.elapsedRealtime() < deadline) SystemClock.sleep(100)
                assertEquals(expected, transport.read(target))
                assertEquals("off", transport.read(other))
            }
        } finally {
            credential.fill('\u0000')
            invalid.fill('\u0000')
        }
    }
}
