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
                        HaLightAdapter(HomeAssistantTransport(secret, active, tls, HomeRequestGate(authority, grant, scope, bound, security)))
                    }
                assertEquals(HomeResult.BLOCKED, dispatch(event.copy(source = Source.SIMULATED), context).result)
                assertEquals(HomeResult.BLOCKED, dispatch(event, null).result)
                assertEquals(initialCount + index, commandCount())
                // Inject only the decoded event after recognition. This test exercises the Android
                // authorization and real HTTPS service without a microphone or speech provider.
                val fresh = event.copy(issuedAt = SystemClock.elapsedRealtime())
                assertEquals(HomeObservation(HomeResult.CONFIRMED, expected), dispatch(fresh, context))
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
