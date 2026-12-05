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
import java.security.KeyStore
import java.util.UUID

/** Synthetic, isolated records only. This exercises real Keystore/preferences,
 * Room, the backup cipher and the existing diagnostic export boundary. */
@RunWith(AndroidJUnit4::class)
class Phase02PrivacyMaterialTest {
    @Test fun m13RecognitionRejectsInvalidAbsentOldAndRevokedContextBeforeProvider(){
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val authority=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
        authority.bindProfile("voice-fixture")
        val current=authority.securityContext()
        instrumentation.runOnMainSync{
            val speech=LocalSpeechLab(ctx,authority)
            try{
                for(bad in listOf(null,current.copy(schemaVersion=0),current.copy(schemaVersion=2),current.copy(generation=-1),current.copy(profileId="other"))){
                    speech.listenAuthorized(bad){_,_->fail("Rejected context recognized")}
                    assertFalse(speech.listening);assertNull(speech.recognized)
                    assertEquals("Contexto de voz indisponível",speech.status)
                    speech.listenWithThresholdAuthorized(.95,bad){_,_->fail("Rejected context recognized")}
                    assertFalse(speech.listening);assertNull(speech.recognized)
                    assertEquals("Contexto de voz indisponível",speech.status)
                }
                authority.revokeAll()
                speech.listenAuthorized(current){_,_->fail("Revoked context recognized")}
                assertFalse(speech.listening);assertNull(speech.recognized)
                assertEquals("Contexto de voz indisponível",speech.status)
            }finally{speech.close()}
        }
    }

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
                    assertFalse(speech.speaking);assertFalse(speech.listening)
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

    @Test fun authorizedMicrophoneSessionIsLocalAndLeavesNoNewAudioFiles(){
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        org.junit.Assume.assumeTrue("Dedicated packet capture fixture",androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("mmbCapture")=="true")
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        assertEquals(android.content.pm.PackageManager.PERMISSION_GRANTED,ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO))
        assertTrue("No on-device recognizer: positive voice evidence unavailable",android.speech.SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx))
        val roots=listOfNotNull(File(ctx.applicationInfo.dataDir),ctx.getExternalFilesDir(null),ctx.externalCacheDir).distinct()
        fun inventory()=roots.flatMap{root->root.walkTopDown().maxDepth(16).filter{it.isFile&&it.extension.lowercase() in setOf("wav","pcm","aac","m4a","ogg","mp3","flac","amr","3gp","raw")}.map{it.absolutePath to it.length()}.toList()}.toSet()
        val before=inventory()
        val a=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
        var lab:LocalSpeechLab?=null
        var ready=false
        val scenario=androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java)
        try{
            scenario.onActivity{activity->
                assertTrue("Microphone capture requires foreground Activity",activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
                val speech=LocalSpeechLab(activity,a);lab=speech
                speech.listenAuthorized(a.securityContext())
            }
            val deadline=android.os.SystemClock.elapsedRealtime()+8000
            while(!ready&&android.os.SystemClock.elapsedRealtime()<deadline){
                instrumentation.runOnMainSync{ready=lab!!.listening&&lab!!.status=="Fale apenas o nome de um feitiço"}
                if(!ready)Thread.sleep(25)
            }
            var providerStatus=""
            instrumentation.runOnMainSync{providerStatus=lab!!.status}
            assertTrue("On-device provider did not report microphone readiness: "+providerStatus,ready)
            Thread.sleep(750)
            instrumentation.runOnMainSync{a.revokeAll()}
            var stopped=false
            val stopDeadline=android.os.SystemClock.elapsedRealtime()+2000
            while(!stopped&&android.os.SystemClock.elapsedRealtime()<stopDeadline){
                instrumentation.runOnMainSync{stopped=!lab!!.listening}
                if(!stopped)Thread.sleep(25)
            }
            assertTrue("Microphone session not stopped after revocation",stopped)
            assertEquals(before,inventory())
        }finally{
            try{instrumentation.runOnMainSync{lab?.close()}}finally{scenario.close()}
        }
        // This verifies one live provider session and known audio file extensions in
        // app-owned directories, not the private storage of the system recognizer.
    }

    @Test fun grantedMicrophoneWithoutForegroundCannotStartLocalRecognition(){
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        org.junit.Assume.assumeTrue("Dedicated positive-permission fixture",
            androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("mmbCapture")=="true")
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        assertEquals(android.content.pm.PackageManager.PERMISSION_GRANTED,ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO))
        val authority=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
        instrumentation.runOnMainSync{
            val speech=LocalSpeechLab(ctx,authority)
            try{
                speech.listenAuthorized(authority.securityContext()){_,_->fail("Background recognition delivered result")}
                assertFalse(speech.listening)
                assertNull(speech.recognized)
                assertEquals("Reconhecimento exige tela em primeiro plano",speech.status)
            }finally{speech.close()}
        }
    }

    @Test fun deniedMicrophoneDoesNotStartRecognitionOrPersistAudioDuringOfflineCapture(){
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        org.junit.Assume.assumeTrue("Dedicated packet capture fixture",androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("mmbCapture")=="true")
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        assertEquals(android.content.pm.PackageManager.PERMISSION_DENIED,ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO))
        val root=File(ctx.applicationInfo.dataDir)
        fun audioFiles()=root.walkTopDown().maxDepth(8).filter{it.isFile&&it.extension.lowercase() in setOf("wav","pcm","aac","m4a","ogg","mp3","flac","amr","3gp")}.map{it.relativeTo(root).path to it.length()}.toSet()
        val before=audioFiles()
        val authority=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
        var lab:LocalSpeechLab?=null
        try{
            instrumentation.runOnMainSync{
                val speech=LocalSpeechLab(ctx,authority);lab=speech
                speech.listen{_,_->fail("Recognition ran without microphone permission")}
                assertFalse(speech.listening);assertFalse(speech.speaking)
                assertNull(speech.recognized)
                assertEquals("Permissão de microfone necessária",speech.status)
                authority.revokeAll()
                speech.stop()
            }
            assertEquals(before,audioFiles())
        }finally{instrumentation.runOnMainSync{lab?.close()}}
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
        val pinVault=ParentPinVault(ctx,ns)
        val tvVault=TvCredentialVault(ctx)
        val source=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        val destination=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        try{
            assertTrue(pinVault.enroll(pin.toCharArray(),pin.toCharArray()))
            assertTrue(tvVault.save(target,secret,true,tvVault.generation(target)))
            val restored=checkNotNull(tvVault.read(target,true))
            try{assertArrayEquals(secret,restored)}finally{restored.fill('\u0000')}
            val prefsRoot=File(ctx.applicationInfo.dataDir,"shared_prefs")
            val pinXml=File(prefsRoot,ns+".xml").readText()
            assertFalse(pinXml.contains(">"+pin+"</string>"))
            assertFalse(pinXml.contains("value=\""+pin+"\""))
            val tvXml=File(prefsRoot,"tv_pairing_private.xml").readText()
            assertFalse(tvXml.contains(canary))
            val id=UUID.randomUUID().toString()
            source.dao().createProfile(ProfileRow(id,"Aprendiz","LEFT"))
            val encrypted=LocalBackup.export(source,pass)
            val plain=BackupCipher.decrypt(encrypted,pass)
            try{
                val json=JSONObject(plain.toString(Charsets.UTF_8))
                assertEquals(setOf("schema","profiles","attempts","favorites","school","duels","adventures","games","spells","practicePreferences"),json.keys().asSequence().toSet())
                assertEquals(setOf("id","nickname","handedness"),json.getJSONArray("profiles").getJSONObject(0).keys().asSequence().toSet())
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
            KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry("mundomagia.test.$ns")}
        }
        Unit
    }
}
