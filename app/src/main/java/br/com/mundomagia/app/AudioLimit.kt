package br.com.mundomagia.app

import android.content.Context
import br.com.mundomagia.domain.AudioSafetyPolicy
import java.security.KeyStore

/** Local safety preference, stored outside exportable profiles and backups. It keeps the file of the earlier
 * versions so the limit already chosen survives the update; the old password in it is erased. */
internal class AudioLimit(context: Context, private val namespace: String = "parent_pin_private") {
    private val prefs = context.applicationContext.getSharedPreferences(namespace, Context.MODE_PRIVATE)

    // A corrupt or out-of-range preference must not enable audio.
    fun percent(): Int = runCatching {
        prefs.getInt(KEY, AudioSafetyPolicy.DEFAULT_PERCENT).takeIf(AudioSafetyPolicy::validCeiling) ?: 0
    }.getOrDefault(0)

    fun save(percent: Int, answer: DeviceOwnerAnswer): Boolean = synchronized(lock) {
        answer == DeviceOwnerAnswer.CONFIRMED && AudioSafetyPolicy.validCeiling(percent) && prefs.saved { putInt(KEY, percent) }
    }

    /** Nothing of the former password stays on the phone. */
    fun forgetFormerPin() = synchronized(lock) {
        val old = prefs.all.keys - KEY
        if (old.isNotEmpty()) prefs.saved { old.forEach { remove(it) } }
        val alias = if (namespace == "parent_pin_private") "mundomagia.parent.pin.hmac.v1" else "mundomagia.test.$namespace"
        KeyStore.getInstance("AndroidKeyStore").apply { load(null); if (containsAlias(alias)) deleteEntry(alias) }
        Unit
    }

    private companion object { const val KEY = "audio_ceiling_percent"; val lock = Any() }
}
