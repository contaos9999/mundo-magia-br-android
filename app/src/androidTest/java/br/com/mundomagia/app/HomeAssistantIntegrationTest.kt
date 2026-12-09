package br.com.mundomagia.app

import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.*
import java.io.FileNotFoundException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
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
        val tls = HandshakeCertificates.Builder().addTrustedCertificate(cert).build()
        val base = "https://10.0.2.2:8444"
        val target = checkNotNull(HomeEndpoint.parse(base, "light.mmb_fixture_light"))
        val other = checkNotNull(HomeEndpoint.parse(base, "light.mmb_other_light"))
        val missing = checkNotNull(HomeEndpoint.parse(base, "light.mmb_missing"))
        val transport = HomeAssistantTransport(credential, { true }, tls,null)
        val invalid = "invalid-ci-token".toCharArray()
        val authority=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        try {
            val end = SystemClock.elapsedRealtime() + 10_000
            while (transport.read(target) != "off" && SystemClock.elapsedRealtime() < end) SystemClock.sleep(200)
            assertEquals("off", transport.read(target))
            assertEquals("off", transport.read(other))
            assertEquals(mapOf(target.entity to "off"), transport.readAllowlist(base, setOf(target.entity, missing.entity)))
            assertNull(transport.read(missing))
            assertNull(HomeAssistantTransport(invalid, { true }, tls,null).read(target))
            assertNull(HomeAssistantTransport(credential) { true }.read(target))
            assertNull(HomeAssistantTransport(credential, { true }, tls,null).read(
                checkNotNull(HomeEndpoint.parse("https://10.0.2.2:8445", target.entity))
            ))
            assertEquals(HomeResult.BLOCKED, ExplicitHomeAction.execute(
                target, HomeOperation.TURN_ON, authority, null, transport,
            ).result)
            assertEquals("off", transport.read(target))

            // Revocation before dispatch must not send a write, even when the
            // supplied local predicate remains true.
            val rejectedTarget=protectedActionTarget(target.base,target.entity,HomeOperation.TURN_ON.name)
            val rejected=checkNotNull(authority.issue(authority.generation(),ProtectedScope.HOME_ASSISTANT_POWER,rejectedTarget,true,true))
            val blocked=HomeAssistantTransport(credential,{true},tls,HomeRequestGate(authority,rejected,ProtectedScope.HOME_ASSISTANT_POWER,rejectedTarget))
            authority.revoke(rejected)
            assertFalse(blocked.power(target,true))
            assertEquals("off",transport.read(target))

            for ((operation, expected) in listOf(HomeOperation.TURN_ON to "on", HomeOperation.TURN_OFF to "off")) {
                val bound=protectedActionTarget(target.base,target.entity,operation.name)
                val grant=checkNotNull(authority.issue(authority.generation(),ProtectedScope.HOME_ASSISTANT_POWER,bound,true,true))
                val permitted={authority.allows(grant,ProtectedScope.HOME_ASSISTANT_POWER,bound)}
                val result = try {
                    ExplicitHomeAction.execute(target,operation,authority,grant,HomeAssistantTransport(credential,permitted,tls,HomeRequestGate(authority,grant,ProtectedScope.HOME_ASSISTANT_POWER,bound)))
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


    /** E2E-008 Gesture First: real isolated HA, real PIN vault and TLS; IMU/BLE provenance is a virtual fixture. */
    @Test fun gestureFirstLumosAndNoxEachWriteOnceToRealHomeAssistant() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val assets = inst.context.assets
        val cert = try {
            assets.open("mmb-ha-ci.pem").use {
                CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
            }
        } catch (_: FileNotFoundException) { null }
        assumeNotNull(cert)
        val tls = HandshakeCertificates.Builder().addTrustedCertificate(checkNotNull(cert)).build()
        val secret = assets.open("mmb-ha-ci-token.txt").bufferedReader().use { it.readText().trim().toCharArray() }
        val base = "https://10.0.2.2:8444"
        val endpoint = checkNotNull(HomeEndpoint.parse(base, "light.mmb_fixture_light"))
        val other = checkNotNull(HomeEndpoint.parse(base, "light.mmb_other_light"))
        val readback = HomeAssistantTransport(secret, { true }, tls, null){ timing ->
            android.util.Log.i("MMBR_RNF06","HA_READBACK method=${timing.method} outcome=${timing.outcome} status=${timing.httpStatus} elapsed_ms=${timing.elapsedMs}")
        }
        val context = inst.targetContext.applicationContext
        val namespace = "gesture-ha-" + java.util.UUID.randomUUID()
        val vault = ParentPinVault(context, namespace)
        val pin = "815703".toCharArray()
        val calibration = PhysicalImuCalibration(listOf(0.0, 0.0, 0.0), listOf(0.0, 0.0, 1000.0), 10.0)
        fun capture(direction: Int, start: Long, amplitude: Int): TimedImuFeature {
            val raw = List(36) { i -> ImuSample(direction * (i - 4).coerceAtLeast(0) * amplitude, 0, 0, 0, 0, 1000) }
            val packets = IndexedImuCapture()
            raw.chunked(12).forEachIndexed { index, packet ->
                packets.append(CasterReport.Imu(index * 12, packet), true, start + 50 + index * 120)
            }
            return checkNotNull(packets.finishTimed(calibration))
        }
        val model = PhysicalTemplateModel(1, LabGesture.entries.associateWith { label ->
            when (label) {
                LabGesture.UP -> capture(1, 1000, 90).feature
                LabGesture.DOWN -> capture(-1, 1000, 90).feature
                else -> ImuFeature(List(96) { -.9 })
            }
        })
        fun commandCount(): Int {
            val connection = java.net.URL("$base/api/states/counter.mmb_fixture_commands")
                .openConnection(java.net.Proxy.NO_PROXY) as javax.net.ssl.HttpsURLConnection
            try {
                connection.sslSocketFactory = tls.sslSocketFactory()
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                connection.setRequestProperty("Authorization", "Bearer " + String(secret))
                assertEquals(200, connection.responseCode)
                return org.json.JSONObject(connection.inputStream.bufferedReader().use { it.readText() }).getString("state").toInt()
            } finally { connection.disconnect() }
        }
        val wall = java.time.Instant.parse("2026-12-07T15:00:00Z").toEpochMilli()
        class Session {
            val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime).apply { bindProfile("gesture-ha-fixture") }
            val original = authority.securityContext()
            val target = "gesture-ha-caster-fixture"
            val caster = checkNotNull(authority.issue(original.generation, ProtectedScope.CASTER_LAB, target, true, true))
            val fence = PhysicalLinkFence(authority).also { check(it.bind(caster)) }
            val watch = checkNotNull(authority.watchForContext(caster, ProtectedScope.CASTER_LAB, target, original) {})
            fun intent(direction: Int): PhysicalGestureIntent {
                val start = SystemClock.elapsedRealtime()
                val session = checkNotNull(GestureSpellSession.physicalOfficial(authority, original, start, .85, caster, target, 17, "fixture-binding", 1))
                val feature = capture(direction, start, 100)
                while (SystemClock.elapsedRealtime() < feature.lastPacketAt) SystemClock.sleep(10)
                assertEquals(if (direction > 0) LabGesture.UP else LabGesture.DOWN,
                    session.imu(feature, model, SystemClock.elapsedRealtime()))
                val result = checkNotNull(session.finishPhysical(SystemClock.elapsedRealtime()))
                assertNull(session.finishPhysical(SystemClock.elapsedRealtime()))
                return result
            }
            fun handoff(intent: PhysicalGestureIntent, scene: ResidentialScene, verified: Boolean, confirmed: Boolean = true) =
                authority.handoffPhysicalScene(intent, scene, "", 17, "fixture-binding", 1, verified, confirmed, wall)
            fun execute(scene: ResidentialScene, grant: ProtectedSessionAuthority.Grant, diagnostic: ((HomeRequestTiming)->Unit)? = null): SceneExecution {
                val bound = residentialExecutionTarget(scene, false, "")
                val active = { authority.decisionForContext(grant, ProtectedScope.RESIDENTIAL_SCENE, bound, original) == PolicyDecision.ALLOW }
                val ha = HomeAssistantTransport(secret, active, tls,
                    HomeRequestGate(authority, grant, ProtectedScope.RESIDENTIAL_SCENE, bound, original),diagnostic)
                val port = object : ResidentialPort {
                    override fun read(step: ResidentialStep) =
                        ha.readPowerForScene(checkNotNull(HomeEndpoint.parse(base, step.resource)), step.on)
                    override fun write(step: ResidentialStep) =
                        ha.power(checkNotNull(HomeEndpoint.parse(base, step.resource)), step.on)
                }
                return ResidentialGrant(scene, SystemClock.elapsedRealtime()).executeDelivered(
                    ResidentialAdapterDelivery.forScene(scene,port),true,true,SystemClock::elapsedRealtime,{ wall },authority,
                    grant,false,"",original,false,active)
            }
            fun close() { authority.revokeAll(); watch.close() }
        }
        try {
            assertTrue(vault.enroll(pin.copyOf(), pin.copyOf()))
            assertEquals("off", readback.read(endpoint))
            assertEquals("off", readback.read(other))
            val initial = commandCount()
            for ((index, direction) in listOf(1, -1).withIndex()) {
                val spell = if (direction > 0) "lumos" else "nox"
                val expected = if (direction > 0) "on" else "off"
                val before = if (direction > 0) "off" else "on"
                val scene = ResidentialSceneStorage.decode(ResidentialSceneStorage.encode(
                    ResidentialScene("Gesture HA $spell", SceneProvider.HA, base,
                        listOf(ResidentialStep(endpoint.entity, direction > 0)), SceneWindow(0, 1439, "UTC"), spell)))
                assertTrue(scene.valid())

                // A simulated gesture cannot mint a physical intent.
                val simulated = Session()
                try {
                    val start = SystemClock.elapsedRealtime()
                    val attempt = checkNotNull(GestureSpellSession.official(simulated.authority, simulated.original, Source.SIMULATED, start, .85))
                    val finish = start + 800
                    assertTrue(attempt.trace(TrajectoryRecognizer.fixture(if (direction > 0) LabGesture.UP else LabGesture.DOWN,
                        "gesture-ha-fixture", finish), finish))
                    assertNull(attempt.finishPhysical(finish))
                } finally { simulated.close() }

                val denied = Session()
                try {
                    val intent = denied.intent(direction)
                    assertEquals(spell, intent.spellId)
                    val invalid = vault.verify("472851".toCharArray())
                    assertFalse(invalid)
                    assertNull(denied.handoff(intent, scene, invalid))
                    assertNull(denied.handoff(intent, scene, true))
                } finally { denied.close() }
                val unconfirmed = Session()
                try {
                    val intent = unconfirmed.intent(direction)
                    assertNull(unconfirmed.handoff(intent, scene, vault.verify(pin.copyOf()), false))
                } finally { unconfirmed.close() }
                val lost = Session()
                try {
                    val intent = lost.intent(direction)
                    val grant = checkNotNull(lost.handoff(intent, scene, vault.verify(pin.copyOf())))
                    lost.watch.close()
                    lost.fence.lose()
                    assertEquals(1, lost.execute(scene, grant).remaining)
                } finally { lost.close() }
                assertEquals(initial + index, commandCount())
                assertEquals(before, readback.read(endpoint))

                val live = Session()
                try {
                    val intent = live.intent(direction)
                    assertEquals(spell, intent.spellId)
                    val verified = vault.verify(pin.copyOf())
                    assertTrue(verified)
                    val grant = checkNotNull(live.handoff(intent, scene, verified))
                    assertFalse(live.authority.allows(live.caster, ProtectedScope.CASTER_LAB, live.target))
                    live.watch.close()
                    val different = scene.copy(steps = listOf(ResidentialStep(other.entity, direction > 0)))
                    assertEquals(1, live.execute(different, grant).remaining)
                    val report = live.execute(scene, grant)
                    assertEquals(HomeObservation(HomeResult.CONFIRMED, expected), report.steps.single().result)
                    assertEquals(0, report.remaining)
                    assertEquals(initial + index + 1, commandCount())
                    assertEquals(expected, readback.read(endpoint))
                    assertEquals("off", readback.read(other))
                    assertEquals(1, live.execute(scene, grant).remaining)
                    assertNull(live.handoff(intent, scene, verified))
                    live.fence.lose()
                    assertEquals(1, live.execute(scene, grant).remaining)
                    assertEquals(initial + index + 1, commandCount())
                } finally { live.close() }
            }
            assertEquals(initial + 2, commandCount())
            assertEquals("off", readback.read(endpoint))
            assertEquals("off", readback.read(other))

            // RNF-06: independent positive samples over real HTTPS/HA with a
            // software light and synthetic IMU. No human response time or physical LAN claim.
            val durations = mutableListOf<Long>()
            var attempted = 0
            var uncertain = 0
            try {
                repeat(20) { index ->
                    val direction = if (index % 2 == 0) 1 else -1
                    val spell = if (direction > 0) "lumos" else "nox"
                    val expected = if (direction > 0) "on" else "off"
                    val scene = ResidentialSceneStorage.decode(ResidentialSceneStorage.encode(
                        ResidentialScene("RNF06 $spell", SceneProvider.HA, base,
                            listOf(ResidentialStep(endpoint.entity, direction > 0)),
                            SceneWindow(0, 1439, "UTC"), spell)))
                    val live = Session()
                    try {
                        attempted++
                        val intent = live.intent(direction)
                        val start = intent.issuedAt
                        assertEquals(spell, intent.spellId)
                        val pinStart=SystemClock.elapsedRealtime()
                        val pinCpuStart=android.os.Debug.threadCpuTimeNanos()
                        assertTrue(vault.verify(pin.copyOf()))
                        val pinCpuEnd=android.os.Debug.threadCpuTimeNanos()
                        val pinMs=SystemClock.elapsedRealtime()-pinStart
                        val pinThreadCpuMs=if(pinCpuStart>=0&&pinCpuEnd>=pinCpuStart)
                            (pinCpuEnd-pinCpuStart)/1_000_000L else null
                        val grant = checkNotNull(live.handoff(intent, scene, true))
                        live.watch.close()
                        val dispatchStart=SystemClock.elapsedRealtime()
                        val report = live.execute(scene, grant){timing->
                            android.util.Log.i("MMBR_RNF06","RNF06_HTTP index=${index+1} method=${timing.method} outcome=${timing.outcome} status=${timing.httpStatus} elapsed_ms=${timing.elapsedMs} tcp_ms=${timing.tcpMs} tls_ms=${timing.tlsMs} headers_ms=${timing.responseHeadersMs}")
                        }
                        val elapsed = SystemClock.elapsedRealtime() - start
                        android.util.Log.i("MMBR_RNF06","RNF06_PHASE index=${index+1} pin_ms=$pinMs pin_thread_cpu_ms=$pinThreadCpuMs before_dispatch_ms=${dispatchStart-start} dispatch_ms=${SystemClock.elapsedRealtime()-dispatchStart}")
                        val observation = report.steps.singleOrNull()?.result
                        if (observation != HomeObservation(HomeResult.CONFIRMED, expected)) uncertain++
                        android.util.Log.i("MMBR_RNF06",
                            "RNF06_SAMPLE index=${index + 1} spell=$spell elapsed_ms=$elapsed result=${observation?.result}")
                        assertTrue(elapsed >= 0)
                        assertEquals(HomeObservation(HomeResult.CONFIRMED, expected), observation)
                        assertEquals(0, report.remaining)
                        assertEquals(initial + 3 + index, commandCount())
                        assertEquals(expected, readback.read(endpoint))
                        assertEquals("off", readback.read(other))
                        durations.add(elapsed)
                    } finally { live.close() }
                }
            } finally {
                val ordered = durations.sorted()
                val p95 = if (ordered.isEmpty()) null else ordered[kotlin.math.ceil(ordered.size * .95).toInt() - 1]
                val median = if (ordered.isEmpty()) null else
                    (ordered[(ordered.size - 1) / 2].toDouble() + ordered[ordered.size / 2]) / 2.0
                android.util.Log.i("MMBR_RNF06",
                    "RNF06_SUMMARY adapter=HA transport=HTTPS_REST environment=emulator_software_light synthetic_imu=true " +
                    "planned=20 attempted=$attempted confirmed=${ordered.size} failed=${attempted - ordered.size} " +
                    "uncertain=$uncertain median_ms=$median p95_ms=$p95 worst_ms=${ordered.lastOrNull()} " +
                    "virtual_target_met=${ordered.size == 20 && p95 != null && p95 <= 1000} " +
                    "timeout_detail=not_exposed wake=not_applicable physical_claim=false")
            }
            assertEquals("RNF-06 requires all planned confirmed samples",20,durations.size)
            assertTrue("Virtual HA P95 exceeds 1000 ms",durations.sorted()[18]<=1000L)
        } finally {
            secret.fill('\u0000')
            pin.fill('\u0000')
            context.getSharedPreferences(namespace, android.content.Context.MODE_PRIVATE).edit().clear().commit()
            java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry("mundomagia.test.$namespace") }
        }
    }

    @Test fun realHaCredentialVaultReopensAndAuthenticatesOnlyItsEntity(){
        val inst=InstrumentationRegistry.getInstrumentation()
        val assets=inst.context.assets
        val cert=try{assets.open("mmb-ha-ci.pem").use{CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate}}
            catch(_:FileNotFoundException){null}
        assumeNotNull(cert)
        val tls=HandshakeCertificates.Builder().addTrustedCertificate(checkNotNull(cert)).build()
        val secret=assets.open("mmb-ha-ci-token.txt").bufferedReader().use{it.readText().trim().toCharArray()}
        val endpoint=checkNotNull(HomeEndpoint.parse("https://10.0.2.2:8444","light.mmb_fixture_light"))
        val other=checkNotNull(HomeEndpoint.parse(endpoint.base,"light.mmb_other_light"))
        val context=inst.targetContext.applicationContext
        val profile=java.util.UUID.randomUUID().toString()
        val namespace="ha-vault-"+profile
        val parent=ParentPinVault(context,namespace)
        val pin="815703".toCharArray()
        val authority=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val vault=HomeAssistantCredentialVault(context)
        val scope=ProtectedScope.HOME_ASSISTANT_CREDENTIAL
        try{
            authority.bindProfile(profile)
            assertTrue(parent.enroll(pin.copyOf(),pin.copyOf()))
            val target=haCredentialTarget(endpoint,true)
            val grant=checkNotNull(authority.issue(authority.generation(),scope,target,parent.verify(pin.copyOf()),true))
            val security=authority.securityContext()
            val active={authority.decisionForContext(grant,scope,target,security)==PolicyDecision.ALLOW}
            val verified=HomeAssistantTransport(secret,active,tls,HomeRequestGate(authority,grant,scope,target,security)).read(endpoint)
            assertTrue(verified in setOf("on","off"))
            assertTrue(vault.saveAuthorized(endpoint,secret,authority,grant,security))
            authority.revoke(grant)
            val operation=HomeOperation.READ
            val readScope=ProtectedScope.HOME_ASSISTANT_READ
            val bound=protectedActionTarget(endpoint.base,endpoint.entity,operation.name)
            val g=checkNotNull(authority.issue(authority.generation(),readScope,bound,parent.verify(pin.copyOf()),true))
            val ctx=authority.securityContext()
            val allowed={authority.decisionForContext(g,readScope,bound,ctx)==PolicyDecision.ALLOW}
            val reopened=HomeAssistantCredentialVault(context)
            assertNull(reopened.readForOperation(other,operation,authority,g,ctx))
            val loaded=checkNotNull(reopened.readForOperation(endpoint,operation,authority,g,ctx))
            try{
                val observation=ExplicitHomeAction.execute(endpoint,operation,authority,g,
                    HomeAssistantTransport(loaded,allowed,tls,HomeRequestGate(authority,g,readScope,bound,ctx)))
                assertEquals(HomeResult.CONFIRMED,observation.result)
                assertTrue(observation.state in setOf("on","off"))
            }finally{loaded.fill('\u0000')}
            authority.revoke(g)
            val revoke=checkNotNull(authority.issue(authority.generation(),scope,haCredentialTarget(endpoint,false),parent.verify(pin.copyOf()),true))
            assertTrue(vault.revokeAuthorized(endpoint,authority,revoke,authority.securityContext()))
            authority.revoke(revoke)
            val after=checkNotNull(authority.issue(authority.generation(),readScope,bound,true,true))
            assertNull(reopened.readForOperation(endpoint,operation,authority,after,authority.securityContext()))
        }finally{
            authority.revokeAll()
            val cleanup=authority.issue(authority.generation(),scope,haCredentialTarget(endpoint,false),true,true)
            runCatching{vault.revokeAuthorized(endpoint,authority,cleanup,authority.securityContext())}
            authority.revokeAll();secret.fill('\u0000');pin.fill('\u0000')
            context.getSharedPreferences(namespace,android.content.Context.MODE_PRIVATE).edit().clear().commit()
            java.security.KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry("mundomagia.test.$namespace")}
        }
    }

    @Test fun armedLumosAndNoxEachWriteOnceToRealHomeAssistant() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val cert = try {
            assets.open("mmb-ha-ci.pem").use {
                CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
            }
        } catch (_: FileNotFoundException) { null }
        assumeNotNull(cert)
        val tls = HandshakeCertificates.Builder().addTrustedCertificate(checkNotNull(cert)).build()
        val secret = assets.open("mmb-ha-ci-token.txt").bufferedReader().use { it.readText().trim().toCharArray() }
        val base = "https://10.0.2.2:8444"
        val endpoint = checkNotNull(HomeEndpoint.parse(base, "light.mmb_fixture_light"))
        val other = checkNotNull(HomeEndpoint.parse(base, "light.mmb_other_light"))
        val target = checkNotNull(LightTarget.parse(LightProvider.HOME_ASSISTANT, base, endpoint.entity))
        val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val readback = HomeAssistantTransport(secret, { true }, tls, null)

        fun commandCount(): Int {
            val connection = java.net.URL("$base/api/states/counter.mmb_fixture_commands")
                .openConnection(java.net.Proxy.NO_PROXY) as javax.net.ssl.HttpsURLConnection
            try {
                connection.sslSocketFactory = tls.sslSocketFactory()
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 5000
                connection.readTimeout = 5000
                connection.setRequestProperty("Authorization", "Bearer " + String(secret))
                assertEquals(200, connection.responseCode)
                val body = connection.inputStream.bufferedReader().use { it.readText() }
                return org.json.JSONObject(body).getString("state").toInt()
            } finally { connection.disconnect() }
        }

        try {
            assertEquals("off", readback.read(endpoint))
            assertEquals("off", readback.read(other))
            val initialCount = commandCount()
            for ((index, operation) in listOf(LightOperation.ON, LightOperation.OFF).withIndex()) {
                val spell = if (operation == LightOperation.ON) "lumos" else "nox"
                val expected = if (operation == LightOperation.ON) "on" else "off"
                val scope = ProtectedScope.VOICE_LIGHT
                val bound = voiceLightTarget(target, operation, "")
                val start = SystemClock.elapsedRealtime()
                val session = ArmedLightSession(target, start, operation)
                val grant = checkNotNull(authority.issue(authority.generation(), scope, bound, true, true))
                val context = authority.securityContext()
                val event = VoiceLightEvent("ha-lab-$spell", spell, .99, Source.REAL, start)
                fun dispatch(candidate: VoiceLightEvent, security: SecurityContext?) =
                    session.executeAuthorized(candidate, SystemClock.elapsedRealtime(), true, authority, grant, security, "") { active ->
                        HaLightAdapter(HomeAssistantTransport(secret, active, tls, HomeRequestGate(authority, grant, scope, bound, security)) { timing ->
                            android.util.Log.i("MMBR_RNF06", "ARMED_TRACE op=$operation $timing")
                        })
                    }
                assertEquals(HomeResult.BLOCKED, dispatch(event.copy(source = Source.SIMULATED), context).result)
                assertEquals(HomeResult.BLOCKED, dispatch(event, null).result)
                assertEquals(initialCount + index, commandCount())
                // Inject only the decoded event after recognition. This test exercises the Android
                // authorization and real HTTPS service without a microphone or speech provider.
                val fresh = event.copy(issuedAt = SystemClock.elapsedRealtime())
                val observed = dispatch(fresh, context)
                android.util.Log.i("MMBR_RNF06", "ARMED_RESULT op=$operation result=$observed grant="+authority.decisionForContext(grant,scope,bound,context))
                if (observed != HomeObservation(HomeResult.CONFIRMED, expected)) {
                    val probe = runCatching { readback.read(endpoint) }.getOrNull()
                    val count = runCatching { commandCount() }.getOrNull()
                    android.util.Log.i("MMBR_RNF06", "ARMED_FAILURE_PROBE op=$operation state=$probe counterDelta=${count?.minus(initialCount)} expectedDelta=${index+1}")
                }
                assertEquals(HomeObservation(HomeResult.CONFIRMED, expected), observed)
                assertEquals(HomeResult.BLOCKED, dispatch(fresh, context).result)
                authority.revoke(grant)
                assertEquals(HomeResult.BLOCKED, dispatch(fresh, context).result)
                assertEquals(initialCount + index + 1, commandCount())
                assertEquals(expected, readback.read(endpoint))
                assertEquals("off", readback.read(other))
            }
        } finally {
            authority.revokeAll()
            secret.fill('\u0000')
        }
    }

    @Test fun activeScheduledCommandIsRevokedAndAClosedWindowNeverDispatches() {
        org.junit.Assume.assumeTrue("Dedicated active-schedule fixture",
            InstrumentationRegistry.getArguments().getString("mmbScheduleSafety") == "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val assets = instrumentation.context.assets
        val certificate = assets.open("mmb-ha-ci.pem").use {
            CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
        }
        val tls = HandshakeCertificates.Builder().addTrustedCertificate(certificate).build()
        val token = assets.open("mmb-ha-ci-token.txt").bufferedReader().use { it.readText().trim().toCharArray() }
        val context = instrumentation.targetContext.applicationContext
        val appPrefs = context.getSharedPreferences("lighting_schedule_v1", android.content.Context.MODE_PRIVATE)
        val definitions = context.getSharedPreferences("residential_scene_defs", android.content.Context.MODE_PRIVATE)
        val prior = definitions.getStringSet("definitions", null)?.toSet()
        val vault = LightingScheduleVault(context)
        val work = androidx.work.WorkManager.getInstance(context)
        val uniqueWork = "mmb-lighting-schedule"
        val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val base = "https://10.0.2.2:8444"
        val startedCounter = "counter.mmb_schedule_started"
        val finishedCounter = "counter.mmb_schedule_finished"

        fun count(entity: String): Int {
            val conn = java.net.URL("$base/api/states/$entity")
                .openConnection(java.net.Proxy.NO_PROXY) as javax.net.ssl.HttpsURLConnection
            try {
                conn.sslSocketFactory = tls.sslSocketFactory()
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 3000
                conn.readTimeout = 3000
                conn.setRequestProperty("Authorization", "Bearer " + String(token))
                assertEquals(200, conn.responseCode)
                return org.json.JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).getString("state").toInt()
            } finally { conn.disconnect() }
        }

        fun await(label: String, timeout: Long = 20000, condition: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + timeout
            do {
                if (condition()) return
                SystemClock.sleep(75)
            } while (SystemClock.elapsedRealtime() < deadline)
            fail(label)
        }

        fun install(windowOpen: Boolean): String {
            val wall = System.currentTimeMillis()
            val mono = SystemClock.elapsedRealtime()
            val due = wall - wall % 60000
            val at = java.time.Instant.ofEpochMilli(due).atZone(java.time.ZoneOffset.UTC)
            val minute = at.hour * 60 + at.minute
            val windowStart = (minute + if (windowOpen) 0 else 720) % 1440
            val window = SceneWindow(windowStart, (windowStart + 20) % 1440, "UTC")
            val scene = ResidentialScene("Schedule CI", SceneProvider.HA, base,
                listOf(ResidentialStep("light.mmb_schedule_light", true)), window)
            val age = wall - due + 1000
            assertTrue("Emulator uptime too short to construct a due schedule", mono >= age)
            val plan = LightingSchedule(scene, minute, setOf(at.dayOfWeek.value), wall - age, mono - age,
                LightingScheduleVault.boot(context))
            assertEquals(windowOpen, plan.due(wall, mono, plan.boot, 0) != null)
            assertTrue(definitions.edit().putStringSet("definitions", setOf(ResidentialSceneStorage.encode(scene))).commit())
            val scope = ProtectedScope.SCHEDULE_INSTALL
            val target = scheduleInstallTarget(plan, "")
            val grant = checkNotNull(authority.issue(authority.generation(), scope, target, true, true))
            try {
                assertTrue(vault.installAuthorized(plan, token, "", vault.generation(),
                    authority, grant, authority.securityContext()) { true })
            } finally { authority.revoke(grant) }
            return checkNotNull(appPrefs.getString("id", null))
        }

        fun runOnce(id: String) {
            val request = androidx.work.OneTimeWorkRequestBuilder<LightingScheduleWorker>()
                .setInputData(androidx.work.workDataOf("id" to id)).build()
            work.enqueue(request).result.get(10, TimeUnit.SECONDS)
            await("Scheduled worker did not finish") {
                work.getWorkInfoById(request.id).get(2, TimeUnit.SECONDS)?.state ==
                    androidx.work.WorkInfo.State.SUCCEEDED
            }
        }

        try {
            vault.revoke()
            val before = count(startedCounter)
            val finished = count(finishedCounter)
            val active = install(windowOpen = true)
            await("The real WorkManager occurrence never reached Home Assistant", 30000) {
                count(startedCounter) > before
            }
            assertEquals(before + 1, count(startedCounter))
            assertEquals("The server fixture finished before revocation", finished, count(finishedCounter))
            assertEquals(EmergencyStopCoordinator.Result(true, true), EmergencyStopCoordinator.stop(authority, vault) {})
            await("The active WorkManager occurrence was not cancelled") {
                work.getWorkInfosForUniqueWork(uniqueWork).get(2, TimeUnit.SECONDS)
                    .none { !it.state.isFinished }
            }
            assertFalse(vault.active(active))
            assertNull(vault.read(active))
            runOnce(active)
            val blocked = install(windowOpen = false)
            runOnce(blocked)
            assertTrue(vault.active(blocked))
            assertEquals(0L, appPrefs.getLong("claim", -1))
            assertEquals("Revoked or out-of-window work reached Home Assistant", before + 1, count(startedCounter))
        } finally {
            authority.revokeAll()
            vault.revoke()
            work.cancelUniqueWork(uniqueWork).result.get(10, TimeUnit.SECONDS)
            val restore = definitions.edit()
            if (prior == null) restore.remove("definitions") else restore.putStringSet("definitions", prior)
            restore.commit()
            token.fill('\u0000')
        }
    }

    @Test fun virtualMixedSceneReportsTvFailureAndNeverSendsTheRemainingAction() {
        val local = checkNotNull(NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>().firstOrNull {
                HomeEndpoint.parse("https://" + it.hostAddress, "light.scene_first") != null
            })
        val host = checkNotNull(local.hostAddress)
        val certificate = HeldCertificate.Builder().commonName("Mixed scene fixture").rsa2048()
            .addSubjectAlternativeName(host).build()
        val tls = HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(certificate).build().sslContext()
        val executor = Executors.newSingleThreadExecutor()
        val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val secret = "mixed-scene-test".toCharArray()
        try {
            (serverTls.serverSocketFactory.createServerSocket(0, 1, local) as SSLServerSocket).use { server ->
                server.soTimeout = 7000
                val base = "https://$host:${server.localPort}"
                val light = checkNotNull(HomeEndpoint.parse(base, "light.scene_first"))
                val tv = checkNotNull(HomeEndpoint.parse(base, "media_player.scene_tv"))
                val steps = listOf(ResidentialStep(light.entity, true), ResidentialStep(tv.entity, false),
                    ResidentialStep("light.scene_last", true))
                val scene = ResidentialScene("Virtual mixed scene", SceneProvider.HA, base, steps,
                    SceneWindow(480, 1320, "UTC"))
                data class Exchange(val request: String, val entity: String? = null,
                    val code: Int = 200, val payload: String = "")
                fun state(ep: HomeEndpoint, value: String, television: Boolean = false): String =
                    org.json.JSONObject().put("entity_id", ep.entity).put("state", value).apply {
                        if (television) put("attributes", org.json.JSONObject().put("device_class", "tv").put("supported_features", 256))
                    }.toString()
                val exchanges = listOf(
                    Exchange("GET " + light.statePath, payload = state(light, "off")),
                    Exchange("POST " + light.powerPath(true), light.entity),
                    Exchange("GET " + light.statePath, payload = state(light, "on")),
                    Exchange("GET " + tv.statePath, payload = state(tv, "on", true)),
                    Exchange("GET " + tv.statePath, payload = state(tv, "on", true)),
                    Exchange("POST " + tv.powerPath(false), tv.entity, code = 503),
                )
                val serverResult = executor.submit<Boolean> {
                    for (exchange in exchanges) {
                        (server.accept() as SSLSocket).use { socket ->
                            socket.soTimeout = 5000
                            socket.startHandshake()
                            val reader = socket.inputStream.bufferedReader(Charsets.US_ASCII)
                            check(reader.readLine()?.startsWith(exchange.request + " ") == true)
                            var contentLength = 0
                            var bearer = false
                            while (true) {
                                val line = reader.readLine() ?: error("Incomplete HTTPS request")
                                if (line.isEmpty()) break
                                if (line.substringBefore(':').equals("Authorization", ignoreCase = true)) {
                                    bearer = line.substringAfter(':').trim() == "Bearer " + String(secret)
                                }
                                if (line.substringBefore(':').equals("Content-Length", ignoreCase = true)) {
                                    contentLength = line.substringAfter(':').trim().toInt()
                                }
                            }
                            check(bearer)
                            if (exchange.entity != null) {
                                check(contentLength in 1..256)
                                val body = CharArray(contentLength)
                                var offset = 0
                                while (offset < body.size) {
                                    val read = reader.read(body, offset, body.size - offset)
                                    check(read > 0)
                                    offset += read
                                }
                                check(org.json.JSONObject(String(body)).getString("entity_id") == exchange.entity)
                            } else check(contentLength == 0)
                            val status = if (exchange.code == 200) "OK" else "Service Unavailable"
                            val response = exchange.payload.toByteArray(Charsets.UTF_8)
                            val header = "HTTP/1.1 ${exchange.code} $status\r\nContent-Length: ${response.size}\r\nConnection: close\r\n\r\n"
                            socket.outputStream.write(header.toByteArray(Charsets.US_ASCII))
                            socket.outputStream.write(response)
                            socket.outputStream.flush()
                        }
                    }
                    server.soTimeout = 1500
                    try { server.accept().use {}; false } catch (_: SocketTimeoutException) { true }
                }
                val scope = ProtectedScope.RESIDENTIAL_SCENE
                val target = residentialExecutionTarget(scene, false, "")
                val grant = checkNotNull(authority.issue(authority.generation(), scope, target, true, true))
                val security = authority.securityContext()
                val active = { authority.decisionForContext(grant, scope, target, security) == PolicyDecision.ALLOW }
                val ha = HomeAssistantTransport(secret, active, tls, HomeRequestGate(authority, grant, scope, target, security))
                val port = object : ResidentialPort {
                    private fun endpoint(step: ResidentialStep) = checkNotNull(HomeEndpoint.parse(base, step.resource))
                    override fun read(step: ResidentialStep) = ha.readPowerForScene(endpoint(step), step.on)
                    override fun write(step: ResidentialStep) = ha.power(endpoint(step), step.on)
                }
                val wall = java.time.Instant.parse("2026-11-30T15:00:00Z").toEpochMilli()
                fun run(consent: Boolean) = ResidentialGrant(scene, SystemClock.elapsedRealtime()).executeAuthorized(
                    true, true, port, SystemClock::elapsedRealtime, { wall }, authority, grant, false, "", security, consent, active)
                assertEquals(3, run(false).remaining)
                val report = run(true)
                assertEquals(listOf(HomeResult.CONFIRMED, HomeResult.REQUESTED_UNCONFIRMED), report.steps.map { it.result.result })
                assertEquals(1, report.remaining)
                val message = ResidentialSceneSummary.format(report, steps.size)
                assertTrue(message.contains("light.scene_first: estado confirmado"))
                assertTrue(message.contains("media_player.scene_tv: pedido sem confirmação"))
                assertTrue(message.contains("Não iniciadas: 1"))
                assertEquals(3, run(true).remaining)
                assertTrue("Unexpected retry or follow-up command reached the server", serverResult.get(5, TimeUnit.SECONDS))
            }
        } finally {
            authority.revokeAll()
            secret.fill('\u0000')
            executor.shutdownNow()
        }
    }

    @Test fun m29HomeAssistantTransportConsumesVersionedContextBeforeRealTlsRequest(){
        val entity="light.mmb_context_fixture"
        val local=checkNotNull(NetworkInterface.getNetworkInterfaces().toList()
            .flatMap{it.inetAddresses.toList()}.filterIsInstance<Inet4Address>()
            .firstOrNull{HomeEndpoint.parse("https://"+it.hostAddress,entity)!=null})
        val host=checkNotNull(local.hostAddress)
        val cert=HeldCertificate.Builder().commonName("HA context fixture").rsa2048().addSubjectAlternativeName(host).build()
        val serverTls=HandshakeCertificates.Builder().heldCertificate(cert).build().sslContext()
        val clientTls=HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val workers=Executors.newSingleThreadExecutor()
        val a=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        a.bindProfile("ha-fixture")
        val secret="synthetic-context-token".toCharArray()
        try{
            (serverTls.serverSocketFactory.createServerSocket(0,1,local) as SSLServerSocket).use{server->
                server.soTimeout=8000
                val endpoint=checkNotNull(HomeEndpoint.parse("https://"+host+":"+server.localPort,entity))
                val scope=ProtectedScope.HOME_ASSISTANT_READ
                val bound=protectedActionTarget(endpoint.base,endpoint.entity,HomeOperation.READ.name)
                val g=checkNotNull(a.issue(a.generation(),scope,bound,true,true))
                val live=a.securityContext()
                fun transport(context:SecurityContext?)=HomeAssistantTransport(secret,{true},clientTls,HomeRequestGate(a,g,scope,bound,context))
                val peer=workers.submit<Boolean>{
                    (server.accept() as SSLSocket).use{socket->
                        socket.soTimeout=5000
                        socket.startHandshake()
                        val reader=socket.inputStream.bufferedReader(Charsets.US_ASCII)
                        check(reader.readLine()?.startsWith("GET "+endpoint.statePath+" ")==true)
                        var authorized=false
                        while(true){
                            val line=reader.readLine()?:error("Incomplete request")
                            if(line.isEmpty())break
                            if(line=="Authorization: Bearer "+String(secret))authorized=true
                        }
                        check(authorized)
                        val body=org.json.JSONObject().put("entity_id",entity).put("state","off").toString().toByteArray()
                        socket.outputStream.write(("HTTP/1.1 200 OK\r\nContent-Length: "+body.size+"\r\nConnection: close\r\n\r\n").toByteArray(Charsets.US_ASCII))
                        socket.outputStream.write(body);socket.outputStream.flush()
                    }
                    server.soTimeout=1200
                    try{server.accept().use{};false}catch(_:SocketTimeoutException){true}
                }
                for(bad in listOf(null,live.copy(schemaVersion=0),live.copy(schemaVersion=2),live.copy(generation=-1),live.copy(profileId="other"))){
                    assertNull(transport(bad).read(endpoint))
                    assertFalse(transport(bad).power(endpoint,true))
                }
                val valid=transport(live)
                assertEquals("off",valid.read(endpoint))
                a.bindProfile("other")
                assertNull(valid.read(endpoint));assertFalse(valid.power(endpoint,true))
                assertTrue("Unexpected follow-up socket",peer.get(5,TimeUnit.SECONDS))
            }
        }finally{a.revokeAll();workers.shutdownNow();secret.fill('\u0000')}
    }

    @Test fun simulatedTrainingNeverCreatesPhysicalTransportAndExplicitHouseGrantSendsOneWrite(){
        val entity="light.mmb_voice_fixture"
        val local=checkNotNull(NetworkInterface.getNetworkInterfaces().toList().flatMap{it.inetAddresses.toList()}
            .filterIsInstance<Inet4Address>().firstOrNull{HomeEndpoint.parse("https://"+it.hostAddress,entity)!=null})
        val host=checkNotNull(local.hostAddress)
        val cert=HeldCertificate.Builder().commonName("voice dispatch fixture").rsa2048().addSubjectAlternativeName(host).build()
        val serverTls=HandshakeCertificates.Builder().heldCertificate(cert).build().sslContext()
        val clientTls=HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val workers=Executors.newSingleThreadExecutor()
        val authority=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val secret="isolated-voice-fixture".toCharArray()
        try{
            (serverTls.serverSocketFactory.createServerSocket(0,1,local) as SSLServerSocket).use{server->
                server.soTimeout=8000
                val base="https://"+host+":"+server.localPort
                val target=checkNotNull(LightTarget.parse(LightProvider.HOME_ASSISTANT,base,entity))
                val endpoint=checkNotNull(HomeEndpoint.parse(base,entity))
                val bound=voiceLightTarget(target,LightOperation.ON,"")
                val scope=ProtectedScope.VOICE_LIGHT
                val now=SystemClock.elapsedRealtime()
                val event=VoiceLightEvent("synthetic-event","lumos",.99,Source.SIMULATED,now)
                var created=0
                fun attempt(source:VoiceLightEvent,grant:ProtectedSessionAuthority.Grant?,context:SecurityContext?,t:LightTarget=target):HomeObservation=
                    ArmedLightSession(t,now,LightOperation.ON).executeAuthorized(source,SystemClock.elapsedRealtime(),true,authority,grant,context,""){active->
                        created++
                        HaLightAdapter(HomeAssistantTransport(secret,active,clientTls,HomeRequestGate(authority,checkNotNull(grant),scope,bound,context)))
                    }
                assertEquals(HomeResult.BLOCKED,attempt(event,null,authority.securityContext()).result)
                val wrong=checkNotNull(authority.issue(authority.generation(),ProtectedScope.HOME_ASSISTANT_POWER,bound,true,true))
                assertEquals(HomeResult.BLOCKED,attempt(event.copy(source=Source.REAL),wrong,authority.securityContext()).result)
                authority.revoke(wrong)
                val g=checkNotNull(authority.issue(authority.generation(),scope,bound,true,true))
                val live=authority.securityContext()
                assertEquals(HomeResult.BLOCKED,attempt(event,g,live).result)
                assertEquals(HomeResult.BLOCKED,attempt(event.copy(source=Source.REAL),g,live.copy(schemaVersion=0)).result)
                assertEquals(HomeResult.BLOCKED,attempt(event.copy(source=Source.REAL),g,live,checkNotNull(LightTarget.parse(LightProvider.HOME_ASSISTANT,base,"light.other"))).result)
                assertEquals(0,created)
                val peer=workers.submit<Boolean>{
                    for(path in listOf("POST "+endpoint.powerPath(true),"GET "+endpoint.statePath)){
                        (server.accept() as SSLSocket).use{socket->
                            socket.soTimeout=5000;socket.startHandshake()
                            val reader=socket.inputStream.bufferedReader(Charsets.US_ASCII)
                            check(reader.readLine()?.startsWith(path+" ")==true)
                            var length=0;var bearer=false
                            while(true){
                                val line=reader.readLine()?:error("Incomplete request")
                                if(line.isEmpty())break
                                if(line=="Authorization: Bearer "+String(secret))bearer=true
                                if(line.substringBefore(':').equals("Content-Length",true))length=line.substringAfter(':').trim().toInt()
                            }
                            check(bearer)
                            if(path.startsWith("POST")){
                                check(length in 1..256)
                                val raw=CharArray(length);var offset=0
                                while(offset<raw.size){val n=reader.read(raw,offset,raw.size-offset);check(n>0);offset+=n}
                                check(org.json.JSONObject(String(raw)).getString("entity_id")==entity)
                            }
                            val body=if(path.startsWith("GET"))org.json.JSONObject().put("entity_id",entity).put("state","on").toString().toByteArray()else ByteArray(0)
                            socket.outputStream.write(("HTTP/1.1 200 OK\r\nContent-Length: "+body.size+"\r\nConnection: close\r\n\r\n").toByteArray(Charsets.US_ASCII))
                            socket.outputStream.write(body);socket.outputStream.flush()
                        }
                    }
                    server.soTimeout=1200
                    try{server.accept().use{};false}catch(_:SocketTimeoutException){true}
                }
                // Synthetic callback injection tests the downstream authorization boundary,
                // not physical speech or the acoustic recognizer.
                val fresh=event.copy(source=Source.REAL,issuedAt=SystemClock.elapsedRealtime())
                assertEquals(HomeObservation(HomeResult.CONFIRMED,"on"),attempt(fresh,g,live))
                assertEquals(HomeResult.BLOCKED,attempt(fresh,g,live).result)
                authority.revoke(g)
                assertEquals(HomeResult.BLOCKED,attempt(fresh,g,live).result)
                assertEquals(1,created)
                assertTrue("Unexpected additional physical transport",peer.get(5,TimeUnit.SECONDS))
            }
        }finally{authority.revokeAll();workers.shutdownNow();secret.fill('\u0000')}
    }

    @Test fun tlsTemplatesShareTrustButNeverPoolsOrFixtureIdentities(){
        val cert=HeldCertificate.Builder().commonName("template isolation fixture").rsa2048().build()
        val a=HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val b=HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val first=HomeTlsClientTemplates.newBuilder(a).build()
        val second=HomeTlsClientTemplates.newBuilder(a).build()
        val separate=HomeTlsClientTemplates.newBuilder(b).build()
        val system=HomeTlsClientTemplates.newBuilder(null).build()
        val systemAgain=HomeTlsClientTemplates.newBuilder(null).build()
        try{
            assertSame(first.sslSocketFactory,second.sslSocketFactory)
            assertNotSame(first.connectionPool,second.connectionPool)
            assertNotSame(first.sslSocketFactory,separate.sslSocketFactory)
            assertNotSame(first.sslSocketFactory,system.sslSocketFactory)
            assertSame(system.sslSocketFactory,systemAgain.sslSocketFactory)
            assertNotSame(system.connectionPool,systemAgain.connectionPool)
            for(client in listOf(first,second,separate,system,systemAgain)){
                assertEquals(0,client.connectionPool.connectionCount())
                assertNull(client.cache)
                assertSame(okhttp3.CookieJar.NO_COOKIES,client.cookieJar)
            }
        }finally{listOf(first,second,separate,system,systemAgain).forEach{it.connectionPool.evictAll()}}
    }

    @Test fun reusedTlsConnectionStillChecksEachRequestAndRevocation(){
        HomeLowLatencySockets.createSocket().use{assertTrue(it.tcpNoDelay);assertFalse(it.isConnected)}
        val entity="light.mmb_pool_fixture"
        val local=checkNotNull(NetworkInterface.getNetworkInterfaces().toList().flatMap{it.inetAddresses.toList()}
            .filterIsInstance<Inet4Address>().firstOrNull{HomeEndpoint.parse("https://"+it.hostAddress,entity)!=null})
        val host=checkNotNull(local.hostAddress)
        val cert=HeldCertificate.Builder().commonName("HA pool fixture").rsa2048().addSubjectAlternativeName(host).build()
        val serverTls=HandshakeCertificates.Builder().heldCertificate(cert).build().sslContext()
        val clientTls=HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val workers=Executors.newSingleThreadExecutor()
        val authority=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val secret="synthetic-pool-fixture".toCharArray()
        val finished=CountDownLatch(1)
        try {
            (serverTls.serverSocketFactory.createServerSocket(0,1,local) as SSLServerSocket).use{server->
                server.soTimeout=6000
                val endpoint=checkNotNull(HomeEndpoint.parse("https://"+host+":"+server.localPort,entity))
                val scope=ProtectedScope.HOME_ASSISTANT_POWER
                val bound=protectedActionTarget(endpoint.base,endpoint.entity,HomeOperation.TURN_ON.name)
                val grant=checkNotNull(authority.issue(authority.generation(),scope,bound,true,true))
                val ctx=authority.securityContext()
                val peer=workers.submit<Boolean>{
                    (server.accept() as SSLSocket).use{socket->
                        socket.soTimeout=5000
                        socket.startHandshake()
                        val reader=socket.inputStream.bufferedReader(Charsets.US_ASCII)
                        for((index,path) in listOf("GET "+endpoint.statePath,"POST "+endpoint.powerPath(true),"GET "+endpoint.statePath).withIndex()){
                            check(reader.readLine()?.startsWith(path+" ")==true)
                            var length=0;var authenticated=false
                            while(true){
                                val line=reader.readLine()?:error("Incomplete header")
                                if(line.isEmpty())break
                                if(line.substringBefore(':').equals("Content-Length",true))length=line.substringAfter(':').trim().toInt()
                                if(line=="Authorization: Bearer "+String(secret))authenticated=true
                            }
                            check(authenticated)
                            if(index==1){
                                check(length in 1..256)
                                val body=CharArray(length);var offset=0
                                while(offset<body.size){val n=reader.read(body,offset,body.size-offset);check(n>0);offset+=n}
                                check(org.json.JSONObject(String(body)).getString("entity_id")==entity)
                            }else check(length==0)
                            val response=if(index==1)"[]" else org.json.JSONObject().put("entity_id",entity)
                                .put("state",if(index==0)"off" else "on").toString()
                            val bytes=response.toByteArray(Charsets.UTF_8)
                            socket.outputStream.write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: "+bytes.size+"\r\nConnection: keep-alive\r\n\r\n").toByteArray(Charsets.US_ASCII))
                            socket.outputStream.write(bytes);socket.outputStream.flush()
                        }
                        check(finished.await(5,TimeUnit.SECONDS))
                        socket.soTimeout=800
                        try{check(reader.readLine()==null)}catch(_:SocketTimeoutException){/* no fourth request */}
                    }
                    server.soTimeout=800
                    try{server.accept().use{};false}catch(_:SocketTimeoutException){true}
                }
                val times=mutableListOf<HomeRequestTiming>()
                val transport=HomeAssistantTransport(secret,{true},clientTls,HomeRequestGate(authority,grant,scope,bound,ctx)){times+=it}
                assertEquals("off",transport.read(endpoint))
                assertTrue(transport.power(endpoint,true))
                assertEquals("on",transport.read(endpoint))
                authority.revoke(grant)
                assertFalse(transport.power(endpoint,true))
                assertNull(transport.read(endpoint))
                assertEquals(listOf("GET","POST","GET"),times.map{it.method})
                assertTrue(times.all{it.outcome=="http"&&it.httpStatus==200&&it.elapsedMs>=0})
                finished.countDown()
                assertTrue("Unexpected connection or duplicate request",peer.get(8,TimeUnit.SECONDS))
            }
        }finally{finished.countDown();authority.revokeAll();workers.shutdownNow();secret.fill('\u0000')}
    }

    @Test fun revocationCancelsAlreadyDispatchedRequestWithoutConfirmingOrRepeating() {
        // Real local TLS transport, independent of the external HA fixture.
        // A delivered POST may already affect the device; only confirmation and
        // subsequent requests are denied after revocation.
        val entity="light.mmb_fixture_light"
        val local=checkNotNull(NetworkInterface.getNetworkInterfaces().toList()
            .flatMap{it.inetAddresses.toList()}.filterIsInstance<Inet4Address>()
            .firstOrNull{HomeEndpoint.parse("https://"+it.hostAddress,entity)!=null})
        val host=checkNotNull(local.hostAddress)
        val certificate=HeldCertificate.Builder().commonName("HA isolated fixture")
            .rsa2048().addSubjectAlternativeName(host).build()
        val serverTls=HandshakeCertificates.Builder().heldCertificate(certificate).build().sslContext()
        val clientTls=HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        val arrived=CountDownLatch(1)
        val reply=CountDownLatch(1)
        val workers=Executors.newFixedThreadPool(2)
        val authority=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val credential="local-ha-fixture".toCharArray()
        try {
            (serverTls.serverSocketFactory.createServerSocket(0,1,local) as SSLServerSocket).use { server ->
                server.soTimeout=6000
                val endpoint=checkNotNull(HomeEndpoint.parse("https://"+host+":"+server.localPort,entity))
                val access=ProtectedScope.HOME_ASSISTANT_POWER
                val bound=protectedActionTarget(endpoint.base,endpoint.entity,HomeOperation.TURN_ON.name)
                val grant=checkNotNull(authority.issue(authority.generation(),access,bound,true,true))
                val serverResult=workers.submit<Boolean>{
                    (server.accept() as SSLSocket).use { socket ->
                        socket.soTimeout=5000
                        socket.startHandshake()
                        val reader=socket.inputStream.bufferedReader(Charsets.US_ASCII)
                        check(reader.readLine()?.startsWith("POST "+endpoint.powerPath(true)+" ")==true)
                        var length=-1
                        while(true){
                            val header=reader.readLine()?:error("Incomplete HTTP request")
                            if(header.isEmpty())break
                            if(header.substringBefore(':').equals("Content-Length",ignoreCase=true))
                                length=header.substringAfter(':').trim().toInt()
                        }
                        check(length in 1..256)
                        val body=CharArray(length)
                        var offset=0
                        while(offset<body.size){val n=reader.read(body,offset,body.size-offset);check(n>0);offset+=n}
                        check(org.json.JSONObject(String(body)).getString("entity_id")==entity)
                        arrived.countDown()
                        check(reply.await(5,TimeUnit.SECONDS))
                        runCatching{
                            socket.outputStream.write("HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                            socket.outputStream.flush()
                        }
                    }
                    server.soTimeout=900
                    try { server.accept().use{};false }catch(_:SocketTimeoutException){true}
                }
                val transport=HomeAssistantTransport(credential,{true},clientTls,HomeRequestGate(authority,grant,access,bound))
                val result=workers.submit<HomeObservation>{ExplicitHomeAction.execute(endpoint,HomeOperation.TURN_ON,authority,grant,transport)}
                assertTrue("authorized POST did not reach local TLS server",arrived.await(8,TimeUnit.SECONDS))
                authority.revoke(grant)
                // The response is deliberately withheld until the revoked client returns.
                assertEquals(HomeResult.REQUESTED_UNCONFIRMED,result.get(3,TimeUnit.SECONDS).result)
                assertFalse(transport.power(endpoint,true))
                reply.countDown()
                assertTrue("unexpected follow-up request",serverResult.get(5,TimeUnit.SECONDS))
            }
        } finally {
            authority.revokeAll()
            reply.countDown()
            workers.shutdownNow()
            credential.fill('\u0000')
        }
    }
}
