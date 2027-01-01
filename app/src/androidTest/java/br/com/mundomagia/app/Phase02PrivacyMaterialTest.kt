package br.com.mundomagia.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

/** Synthetic, isolated records only. This exercises real Keystore/preferences,
 * Room, the backup cipher and the existing diagnostic export boundary. */
@RunWith(AndroidJUnit4::class)
class Phase02PrivacyMaterialTest {
    @Test fun m14NarrationRejectsInvalidAbsentOldAndRevokedContextBeforeProvider(){
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val authority=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
        authority.bindProfile("audio-fixture")
        val current=authority.securityContext()
        instrumentation.runOnMainSync{
            val speech=LocalSpeechLab(ctx,authority)
            try{
                speech.applyPreferences(LocalPreferences(sound=true))
                for(bad in listOf(null,current.copy(schemaVersion=0),current.copy(schemaVersion=2),current.copy(generation=-1),current.copy(profileId="other"))){
                    speech.speakAuthorized("Fixture de narração",bad)
                    assertFalse(speech.speaking)
                    assertEquals("Contexto de áudio indisponível",speech.status)
                }
                authority.revokeAll()
                speech.speakAuthorized("Fixture de narração",current)
                assertFalse(speech.speaking)
                assertEquals("Contexto de áudio indisponível",speech.status)
            }finally{speech.close()}
        }
    }

    @Test fun uidAttributionPositiveControl(){
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        org.junit.Assume.assumeTrue("Isolated attribution fixture",androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("mmbCapture")=="true")
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        assertEquals(ctx.applicationInfo.uid,android.os.Process.myUid())
        // UDP only to local loopback; no external service or user data.
        for(host in listOf("127.0.0.1","::1")){
            val payload=byteArrayOf(0x4d,0x4d,0x42,0x02)
            java.net.DatagramSocket().use{socket->
                socket.send(java.net.DatagramPacket(payload,payload.size,java.net.InetAddress.getByName(host),9))
            }
        }
    }

    @Test fun gestureWorksWithoutMicrophoneAndPlaybackCannotSupplyInput(){
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val permission=android.Manifest.permission.RECORD_AUDIO
        val packageInfo=ctx.packageManager.getPackageInfo(ctx.packageName,android.content.pm.PackageManager.GET_PERMISSIONS)
        assertFalse(packageInfo.requestedPermissions.orEmpty().contains(permission))
        assertEquals(android.content.pm.PackageManager.PERMISSION_DENIED,ctx.checkSelfPermission(permission))
        val clock=android.os.SystemClock::elapsedRealtime
        val authority=ProtectedSessionAuthority(clock)
        authority.bindProfile("gesture-fixture")
        val security=authority.securityContext()
        val started=clock()
        val main=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        main.runOnMainSync {
            val speech=LocalSpeechLab(ctx,authority)
            try {
                speech.applyPreferences(LocalPreferences(sound=true))
                val empty=checkNotNull(GestureSpellSession.official(authority,security,Source.SIMULATED,started,.85))
                speech.speak(checkNotNull(SpellBook.byId("lumos")))
                assertNull(empty.finish(started+50))
                speech.applyPreferences(LocalPreferences(sound=false))
                val attempt=checkNotNull(GestureSpellSession.official(authority,security,Source.SIMULATED,started,.85))
                val now=started+700
                assertTrue(attempt.trace(TrajectoryRecognizer.fixture(LabGesture.UP,"gesture-fixture",now),now))
                assertEquals("lumos",attempt.finish(now))
                val revoked=checkNotNull(GestureSpellSession.official(authority,security,Source.SIMULATED,started,.85))
                assertTrue(revoked.trace(TrajectoryRecognizer.fixture(LabGesture.UP,"gesture-fixture",now),now))
                authority.revokeAll()
                assertNull(revoked.finish(now))
            } finally { speech.close() }
        }
    }

    @Test fun persistedVaultsAndDecryptedPortableBackupExcludeSyntheticCredentialsAndRawAudioFields()=runBlocking{
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val ns="privacy-test-"+UUID.randomUUID()
        val pin="815703"
        val canary="fixture-"+UUID.randomUUID()
        val secret=canary.toCharArray()
        val pass=("backup-fixture-"+UUID.randomUUID()).toCharArray()
        val target=checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.LG_WEBOS,"192.168.100.27",
            UUID.randomUUID().toString().replace("-","").repeat(2)))
        val tvVault=TvCredentialVault(ctx)
        val source=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val destination=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        try{
            ctx.getSharedPreferences(ns,Context.MODE_PRIVATE).edit().putString("verifier",pin).putInt("audio_ceiling_percent",12).commit()
            AudioLimit(ctx,ns).forgetFormerPin()
            assertTrue(tvVault.save(target,secret,true,tvVault.generation(target)))
            val restored=checkNotNull(tvVault.read(target,true))
            try{assertArrayEquals(secret,restored)}finally{restored.fill('\u0000')}
            val prefsRoot=File(ctx.applicationInfo.dataDir,"shared_prefs")
            val pinXml=File(prefsRoot,ns+".xml").readText()
            assertFalse(pinXml.contains(pin));assertFalse(pinXml.contains("verifier"))
            assertEquals(12,AudioLimit(ctx,ns).percent())
            val tvXml=File(prefsRoot,"tv_pairing_private.xml").readText()
            assertFalse(tvXml.contains(canary))
            val id=UUID.randomUUID().toString()
            source.dao().createProfile(ProfileRow(id,"Aprendiz","LEFT"))
            source.dao().addDeed(HouseDeedRow(id,"mission:20454",20454))
            val encrypted=LocalBackup.export(source,pass)
            val plain=BackupCipher.decrypt(encrypted,pass)
            try{
                val json=JSONObject(plain.toString(Charsets.UTF_8))
                assertEquals(setOf("schema","profiles","attempts","favorites","school","duels","adventures","games","spells","practicePreferences","deeds"),json.keys().asSequence().toSet())
                assertEquals(11,json.getInt("schema"))
                assertEquals(setOf("profileId","deed","day"),json.getJSONArray("deeds").getJSONObject(0).keys().asSequence().toSet())
                val exportedProfile=json.getJSONArray("profiles").getJSONObject(0)
                assertEquals(setOf("id","nickname","handedness","house"),exportedProfile.keys().asSequence().toSet())
                assertEquals("",exportedProfile.getString("house"))
                assertFalse(json.toString().contains(canary))
                assertFalse(json.toString().contains("\""+pin+"\""))
                val diagnostic=DiagnosticEnvelope.encode(DiagnosticReport.create(DiagnosticMode.PHYSICAL_LAB,
                    android.os.Build.VERSION.SDK_INT,CasterKind.entries.first(),true,82,"token="+canary,2,133))
                // A token-like string must not be copied to a diagnostics export.
                assertFalse(diagnostic.contains(canary))
                assertTrue(DiagnosticEnvelope.verify(diagnostic))
                for(field in listOf("token","pin","rawAudio")){
                    val forged=JSONObject(json.toString()).put(field,canary).toString().toByteArray(Charsets.UTF_8)
                    try{
                        val bad=BackupCipher.encrypt(forged,pass)
                        try{assertTrue(runCatching{LocalBackup.restore(destination,bad,pass)}.isFailure)}
                        finally{bad.fill(0)}
                        assertTrue(destination.dao().profiles().isEmpty())
                    }finally{forged.fill(0)}
                }
                assertEquals(1,LocalBackup.restore(destination,encrypted,pass))
                assertEquals(id,destination.dao().profiles().single().id)
            }finally{plain.fill(0);encrypted.fill(0)}
        }finally{
            source.close();destination.close();secret.fill('\u0000');pass.fill('\u0000')
            tvVault.revoke(target,true)
            ctx.deleteSharedPreferences(ns)
        }
        Unit
    }
}
