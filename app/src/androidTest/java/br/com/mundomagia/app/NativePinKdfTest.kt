package br.com.mundomagia.app

import android.content.Context
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Random
import java.util.Locale
import java.util.UUID
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativePinKdfTest {
    private fun legacy(pin:CharArray,salt:ByteArray):ByteArray{
        val spec=PBEKeySpec(pin,salt,210000,256)
        return try{SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded}
        finally{spec.clearPassword()}
    }

    @Test fun exactVectorsAndLatency(){
        val pin="123456".toCharArray()
        val salt=ByteArray(32){it.toByte()}
        val expected="9b099e659eb584ec2a4a89dfd7ae79848ad60ddf065fd8007b9ca69285ed130f"
        val fixed=NativePinKdf.derive(pin,salt)
        try{assertEquals(expected,fixed.joinToString(""){"%02x".format(it.toInt() and 255)})}
        finally{fixed.fill(0);pin.fill('\u0000');salt.fill(0)}
        val random=Random(42)
        val times=mutableListOf<Long>()
        repeat(20){
            val p=String.format(Locale.ROOT,"%06d",random.nextInt(1000000)).toCharArray()
            val s=ByteArray(32).also{random.nextBytes(it)}
            val a=legacy(p,s)
            val start=SystemClock.elapsedRealtime()
            val b=NativePinKdf.derive(p,s)
            times+=SystemClock.elapsedRealtime()-start
            try{assertTrue(MessageDigest.isEqual(a,b))}
            finally{a.fill(0);b.fill(0);p.fill('\u0000');s.fill(0)}
        }
        val ordered=times.sorted()
        android.util.Log.i("MMBR_PIN_PROBE","vectors=21 samples=20 p95_ms="+ordered[18]+" worst_ms="+ordered.last())
        // Engineering feasibility threshold only. The original whole-path
        // HA test keeps its separate RNF06 acceptance threshold.
        // The 300 ms engineering budget applies only to the virtual x86_64
        // laboratory; compatibility and lockout are mandatory on every ABI.
        if(android.os.Build.SUPPORTED_ABIS.firstOrNull()=="x86_64"&&
            android.os.Build.FINGERPRINT.contains("generic",ignoreCase=true))
            assertTrue("Native KDF did not leave sufficient budget for RNF06",ordered[18]<=300)
        for(bad in listOf("12345","12345x","1234567")){
            assertTrue(runCatching{NativePinKdf.derive(bad.toCharArray(),ByteArray(32))}.exceptionOrNull() is IllegalArgumentException)
        }
        assertTrue(runCatching{NativePinKdf.derive("123456".toCharArray(),ByteArray(31))}.exceptionOrNull() is IllegalArgumentException)
    }

    @Test fun existingKeystoreVaultOpensWithoutChangingVerifier(){
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val ns="native-pin-legacy-"+UUID.randomUUID()
        val alias="mundomagia.test.$ns"
        val prefs=ctx.getSharedPreferences(ns,Context.MODE_PRIVATE)
        val salt=ByteArray(32){it.toByte()}
        val pin="123456".toCharArray()
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        try{
            val key=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256,"AndroidKeyStore").apply{
                init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                    .setDigests(KeyProperties.DIGEST_SHA256).build())
            }.generateKey()
            val derived=legacy(pin,salt)
            val verifier=try{Mac.getInstance("HmacSHA256").apply{init(key)}.doFinal(derived)}finally{derived.fill(0)}
            val encoded=try{Base64.encodeToString(verifier,Base64.NO_WRAP)}finally{verifier.fill(0)}
            assertTrue(prefs.edit().putString("salt",Base64.encodeToString(salt,Base64.NO_WRAP))
                .putString("verifier",encoded).putInt("failures",0).putLong("last",0).putLong("until",0).commit())
            val vault=ParentPinVault(ctx,ns)
            assertTrue(vault.verify(pin.copyOf()))
            assertEquals(encoded,prefs.getString("verifier",null))
            assertFalse(vault.verify("654321".toCharArray()))
            assertEquals(1,prefs.getInt("failures",0))
            assertTrue(ParentPinVault(ctx,ns).verify(pin.copyOf()))
            assertEquals(0,prefs.getInt("failures",-1))
            assertEquals(encoded,prefs.getString("verifier",null))
        }finally{pin.fill('\u0000');salt.fill(0);prefs.edit().clear().commit();ks.deleteEntry(alias)}
    }
}
