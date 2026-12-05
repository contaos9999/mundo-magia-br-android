package br.com.mundomagia.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import br.com.mundomagia.domain.MatterRevocationLedger
import br.com.mundomagia.domain.MatterPairingRegistry
import chip.platform.KeyValueStoreManager
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** The Matter SDK's persisted operational keys never enter backup or plain preferences. */
internal class MatterFabricStorage(
    context: Context,
    namespace: String = "matter_fabric_v1",
) : KeyValueStoreManager {
    private val preferences = context.applicationContext.getSharedPreferences(namespace, Context.MODE_PRIVATE)
    private val alias = "br.com.mundomagia.$namespace"

    @Volatile
    private var healthy = true

    private val random = SecureRandom()

    class FabricIdentity(val id: Long, val ipk: ByteArray)

    fun healthy(): Boolean = healthy

    private fun secretKey(): SecretKey {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keys.getKey(alias, null)
        if (existing != null) return existing as SecretKey
        check(preferences.all.isEmpty())
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
        }.generateKey()
    }

    private inline fun <T> access(key: String, block: () -> T): T = synchronized(processLock) {
        check(healthy)
        require(key.length in 1..128 && key.none { it.isISOControl() })
        try {
            block()
        } catch (_: Exception) {
            healthy = false
            // Upstream JNI prints exception messages. Do not pass credentials or storage keys.
            throw IllegalStateException("Matter secure storage unavailable")
        }
    }

    override fun get(key: String): String? = access(key) {
        val value = preferences.getString(key, null) ?: return@access null
        require(value.length in 40..7500)
        val encrypted = Base64.decode(value, Base64.NO_WRAP)
        require(encrypted.size >= 28)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, encrypted, 0, 12))
        cipher.updateAAD(key.toByteArray(Charsets.UTF_8))
        val plain = cipher.doFinal(encrypted, 12, encrypted.size - 12)
        try {
            plain.toString(Charsets.UTF_8)
        } finally {
            plain.fill(0)
        }
    }

    private fun encrypt(key:String,value:String):String {
        require(key.length in 1..128 && key.none { it.isISOControl() })
        require(value.length <= 5500)
        val plain = value.toByteArray(Charsets.UTF_8)
        try {
            require(plain.size <= 5500)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            check(cipher.iv.size == 12)
            cipher.updateAAD(key.toByteArray(Charsets.UTF_8))
            return Base64.encodeToString(cipher.iv + cipher.doFinal(plain), Base64.NO_WRAP)
        } finally {
            plain.fill(0)
        }
    }

    override fun set(key: String, value: String) = access(key) {
        check(preferences.edit().putString(key, encrypt(key,value)).commit())
    }

    /** Verify all high-water marks and commit the encrypted batch under the same process lock.
     * A failed batch never exposes a new proof. This is not protection against full app-data deletion.
     */
    internal fun recordRevocationEvidence(records:List<MatterRevocationLedger.Record>,now:Long):Boolean =
        synchronized(processLock){
            if(!healthy)return@synchronized false
            val changes=try{MatterRevocationLedger.updates(records,now,::get)}catch(_:Exception){return@synchronized false}
            try{
                val editor=preferences.edit()
                changes.forEach{(key,value)->editor.putString(key,encrypt(key,value))}
                if(!editor.commit()){healthy=false;return@synchronized false}
                true
            }catch(_:Exception){healthy=false;false}
        }

    internal fun pairedNodes():List<MatterPairingRegistry.Node> = synchronized(processLock){
        MatterPairingRegistry.nodes(get(MatterPairingRegistry.NODES))
    }

    internal fun pendingPair():MatterPairingRegistry.Node? = synchronized(processLock){
        get(MatterPairingRegistry.PENDING)?.let(MatterPairingRegistry::decode)
    }

    internal fun beginPair(node:MatterPairingRegistry.Node):Boolean = synchronized(processLock){
        try{
            require(get(MatterPairingRegistry.REMOVAL)==null)
            val value=MatterPairingRegistry.begin(node,get(MatterPairingRegistry.NODES),get(MatterPairingRegistry.PENDING))
            set(MatterPairingRegistry.PENDING,value)
            true
        }catch(_:Exception){false}
    }

    internal fun confirmPair(node:MatterPairingRegistry.Node):Boolean = synchronized(processLock){
        try{
            val value=MatterPairingRegistry.confirm(node,get(MatterPairingRegistry.NODES),get(MatterPairingRegistry.PENDING))
            val committed=preferences.edit().putString(MatterPairingRegistry.NODES,encrypt(MatterPairingRegistry.NODES,value))
                .remove(MatterPairingRegistry.PENDING).commit()
            if(!committed)healthy=false
            committed
        }catch(_:Exception){healthy=false;false}
    }

    internal fun pendingRemoval():MatterPairingRegistry.Node? = synchronized(processLock){
        get(MatterPairingRegistry.REMOVAL)?.let(MatterPairingRegistry::decode)
    }

    internal fun beginRemoval(id:Long):MatterPairingRegistry.Node? = synchronized(processLock){
        try{
            val node=MatterPairingRegistry.removalTarget(id,get(MatterPairingRegistry.NODES),
                get(MatterPairingRegistry.PENDING),get(MatterPairingRegistry.REMOVAL))
            set(MatterPairingRegistry.REMOVAL,MatterPairingRegistry.encode(node))
            node
        }catch(_:Exception){null}
    }

    internal fun confirmRemoval(node:MatterPairingRegistry.Node):Boolean = synchronized(processLock){
        try{
            val remaining=MatterPairingRegistry.remainingAfterRemoval(node,get(MatterPairingRegistry.NODES),
                get(MatterPairingRegistry.PENDING),get(MatterPairingRegistry.REMOVAL))
            val editor=preferences.edit().putString(MatterPairingRegistry.NODES,encrypt(MatterPairingRegistry.NODES,remaining))
                .remove(MatterPairingRegistry.REMOVAL)
            if(pendingPair()==node)editor.remove(MatterPairingRegistry.PENDING)
            val ok=editor.commit();if(!ok)healthy=false
            ok
        }catch(_:Exception){healthy=false;false}
    }

    override fun delete(key: String) = access(key) {
        check(preferences.edit().remove(key).commit())
    }

    fun fabricIdentity(): FabricIdentity = synchronized(processLock) {
        val stored = get(IDENTITY_KEY)
        if (stored != null) {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            try {
                require(bytes.size == 24)
                val id = ByteBuffer.wrap(bytes).long
                require(id > 0)
                return FabricIdentity(id, bytes.copyOfRange(8, 24))
            } finally {
                bytes.fill(0)
            }
        }
        check(preferences.all.isEmpty())
        var id: Long
        do {
            id = random.nextLong() and Long.MAX_VALUE
        } while (id == 0L)
        val ipk = ByteArray(16).also(random::nextBytes)
        val bytes = ByteBuffer.allocate(24).putLong(id).put(ipk).array()
        try {
            set(IDENTITY_KEY, Base64.encodeToString(bytes, Base64.NO_WRAP))
            FabricIdentity(id, ipk)
        } catch (e: Exception) {
            ipk.fill(0)
            throw e
        } finally {
            bytes.fill(0)
        }
    }

    fun confirmFabric(compressedId: Long) = synchronized(processLock) {
        check(compressedId != 0L && healthy)
        val identity = java.lang.Long.toUnsignedString(compressedId, 16)
        val previous = get(COMPRESSED_ID_KEY)
        if (previous == null) set(COMPRESSED_ID_KEY, identity)
        else check(previous == identity)
    }

    private companion object {
        val processLock = Any()
        const val IDENTITY_KEY = "mmb/fabric-identity"
        const val COMPRESSED_ID_KEY = "mmb/compressed-fabric"
    }
}
