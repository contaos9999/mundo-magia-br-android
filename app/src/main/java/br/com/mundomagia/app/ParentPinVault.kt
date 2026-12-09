package br.com.mundomagia.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.os.SystemClock
import android.provider.Settings
import br.com.mundomagia.domain.PinRules
import br.com.mundomagia.domain.AudioSafetyPolicy
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Local parent PIN. No plaintext storage, backup, logs, or remote services. */
class ParentPinVault internal constructor(context:Context,namespace:String) {
    constructor(context:Context):this(context,"parent_pin_private")
    private val appContext=context.applicationContext
    private val prefs=appContext.getSharedPreferences(namespace,Context.MODE_PRIVATE)
    private val alias=if(namespace=="parent_pin_private") "mundomagia.parent.pin.hmac.v1" else "mundomagia.test.$namespace"
    // Vaults recreated by activities/tests share the same preferences and Keystore.
    // A monitor on the instance would allow concurrent enrollment or lost attempts.
    private companion object { val processLock=Any() }
    fun enrolled()=synchronized(processLock){prefs.contains("verifier") || prefs.contains("salt")}
    private fun key(create:Boolean):SecretKey {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        val existing=ks.getKey(alias,null) as? SecretKey
        if(existing!=null)return existing
        check(create){"Chave indisponível"}
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256,"AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY).setDigests(KeyProperties.DIGEST_SHA256).build())
        }.generateKey()
    }
    private fun verifier(pin:CharArray,salt:ByteArray,create:Boolean):ByteArray {
        val derived=if(BuildConfig.PIN_NATIVE_LAB)NativePinKdf.derive(pin,salt) else{
            val spec=PBEKeySpec(pin,salt,210000,256)
            try{SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded}finally{spec.clearPassword()}
        }
        return try{Mac.getInstance("HmacSHA256").apply{init(key(create))}.doFinal(derived)}finally{derived.fill(0)}
    }
    private fun enc(bytes:ByteArray)=Base64.encodeToString(bytes,Base64.NO_WRAP)
    private fun dec(value:String)=Base64.decode(value,Base64.NO_WRAP)
    fun enroll(pin:CharArray,confirmation:CharArray):Boolean = synchronized(processLock) {
        try{
            if(enrolled() || !PinRules.valid(pin) || !pin.contentEquals(confirmation))return@synchronized false
            val salt=ByteArray(32).also{SecureRandom().nextBytes(it)}
            try{
                val v=verifier(pin,salt,true)
                try{return@synchronized prefs.edit().putString("salt",enc(salt)).putString("verifier",enc(v)).putInt("failures",0).putLong("last",0).putLong("until",0).commit()}
                finally{v.fill(0)}
            }finally{salt.fill(0)}
        }finally{pin.fill('\u0000');confirmation.fill('\u0000')}
    }
    fun verify(pin:CharArray):Boolean = synchronized(processLock) {
        try{
            if(!enrolled() || !PinRules.valid(pin))return@synchronized false
            val now=System.currentTimeMillis()
            val elapsed=SystemClock.elapsedRealtime()
            val boot=Settings.Global.getInt(appContext.contentResolver,Settings.Global.BOOT_COUNT,-1)
            val until=prefs.getLong("until",0);val last=prefs.getLong("last",0)
            if(PinRules.blocked(now,until,last))return@synchronized false
            val failures=prefs.getInt("failures",0).coerceIn(0,5)
            if(failures>=5){
                if(!prefs.contains("elapsedUntil")||!prefs.contains("elapsedLast")||!prefs.contains("elapsedBoot")){
                    if(elapsed<0||elapsed>Long.MAX_VALUE-PinRules.lockout(5))return@synchronized false
                    check(prefs.edit().putLong("elapsedLast",elapsed).putLong("elapsedUntil",elapsed+PinRules.lockout(5))
                        .putInt("elapsedBoot",boot).commit()){"Falha ao persistir bloqueio do PIN"}
                    return@synchronized false
                }
                if(PinRules.blockedMonotonic(elapsed,prefs.getLong("elapsedLast",-1),
                    prefs.getLong("elapsedUntil",-1),boot,prefs.getInt("elapsedBoot",-1)))return@synchronized false
            }
            val salt=dec(prefs.getString("salt",null)?:return@synchronized false)
            try{
                val expected=dec(prefs.getString("verifier",null)?:return@synchronized false)
                try{
                    if(salt.size!=32 || expected.size!=32)return@synchronized false
                    val count=if(until>0 && now>=until)0 else prefs.getInt("failures",0).coerceIn(0,5)
                    // Persist the attempt before deriving; interrupted verification still consumes one.
                    val next=(count+1).coerceAtMost(5)
                    val delay=PinRules.lockout(next)
                    if(now<0||elapsed<0||now>Long.MAX_VALUE-delay||elapsed>Long.MAX_VALUE-delay)return@synchronized false
                    val edit=prefs.edit().putInt("failures",next).putLong("last",now).putLong("until",if(delay>0)now+delay else 0L)
                    if(delay>0)edit.putLong("elapsedLast",elapsed).putLong("elapsedUntil",elapsed+delay).putInt("elapsedBoot",boot)
                    else edit.remove("elapsedLast").remove("elapsedUntil").remove("elapsedBoot")
                    if(!edit.commit())return@synchronized false
                    val actual=verifier(pin,salt,false)
                    val ok=try{MessageDigest.isEqual(expected,actual)}finally{actual.fill(0)}
                    if(!ok)return@synchronized false
                    return@synchronized prefs.edit().putInt("failures",0).putLong("last",now).putLong("until",0)
                        .remove("elapsedLast").remove("elapsedUntil").remove("elapsedBoot").commit()
                }finally{expected.fill(0)}
            }finally{salt.fill(0)}
        }finally{pin.fill('\u0000')}
    }

    /** Rotate the existing PIN only after the current PIN and required revocation succeed.
     * The process-wide monitor also serializes enrollment, verification and concurrent rotations.
     * The caller must revoke live sessions before and after invoking this operation.
     */
    internal fun change(current:CharArray,newPin:CharArray,confirmation:CharArray,beforeReplace:()->Boolean):Boolean =
        synchronized(processLock){
            try{
                if(!PinRules.valid(current)||!PinRules.valid(newPin)||!newPin.contentEquals(confirmation)||
                    current.contentEquals(newPin)||!verify(current))return@synchronized false
                val salt=ByteArray(32).also{SecureRandom().nextBytes(it)}
                try{
                    val next=verifier(newPin,salt,false)
                    try{
                        // Do not change credentials if the durable authorization could not be removed.
                        if(!beforeReplace())return@synchronized false
                        return@synchronized prefs.edit().putString("salt",enc(salt)).putString("verifier",enc(next))
                            .putInt("failures",0).putLong("last",System.currentTimeMillis()).putLong("until",0)
                            .remove("elapsedLast").remove("elapsedUntil").remove("elapsedBoot").commit()
                    }finally{next.fill(0)}
                }finally{salt.fill(0)}
            }finally{current.fill('\u0000');newPin.fill('\u0000');confirmation.fill('\u0000')}
        }

    // Local safety preference, stored outside exportable profiles and backups.
    // A corrupt or out-of-range preference must not enable audio.
    internal fun audioCeiling():Int = runCatching{
        prefs.getInt("audio_ceiling_percent",AudioSafetyPolicy.DEFAULT_PERCENT)
            .takeIf(AudioSafetyPolicy::validCeiling)?:0
    }.getOrDefault(0)

    internal fun setAudioCeiling(pin:CharArray,percent:Int):Boolean=synchronized(processLock){
        try{
            if(!AudioSafetyPolicy.validCeiling(percent)||!verify(pin))return@synchronized false
            prefs.edit().putInt("audio_ceiling_percent",percent).commit()
        }finally{pin.fill('\u0000')}
    }
}
