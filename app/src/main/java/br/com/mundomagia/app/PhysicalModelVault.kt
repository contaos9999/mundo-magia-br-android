package br.com.mundomagia.app
import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import br.com.mundomagia.domain.*
import org.json.JSONObject
import org.json.JSONArray
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class PhysicalModelVault(context:Context,profile:String){
    private val id=UUID.fromString(profile).toString()
    private val prefs=context.applicationContext.getSharedPreferences("physical_model_"+id,Context.MODE_PRIVATE)
    private val alias="mundomagia.physical.model.v1"
    private fun key(create:Boolean):SecretKey = synchronized(storeLock) {
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (ks.getKey(alias,null) as? SecretKey)?.let{return@synchronized it}
        check(create)
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())}.generateKey()
    }
    private fun seal(json: JSONObject, purpose: String): String {
        val plain = json.toString().toByteArray(Charsets.UTF_8)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(true))
            cipher.updateAAD(purpose.toByteArray(Charsets.UTF_8))
            return Base64.encodeToString(cipher.iv + cipher.doFinal(plain), Base64.NO_WRAP)
        } finally {
            plain.fill(0)
        }
    }
    private fun open(value: String, purpose: String): JSONObject {
        val bytes = Base64.decode(value, Base64.NO_WRAP)
        require(bytes.size in 29..30000)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes, 0, 12))
        cipher.updateAAD(purpose.toByteArray(Charsets.UTF_8))
        val plain = cipher.doFinal(bytes, 12, bytes.size - 12)
        try {
            return JSONObject(plain.toString(Charsets.UTF_8))
        } finally {
            plain.fill(0)
        }
    }
    private fun encode(m: PhysicalTemplateModel): String = seal(
        JSONObject().put("version", m.version).put("templates", JSONObject().apply {
            m.templates.forEach { (gesture, feature) -> put(gesture.name, JSONArray(feature.values)) }
        }).apply { m.calibration?.let { put("calibration", calibrationJson(it)) } },
        id,
    )
    private fun decode(value: String): PhysicalTemplateModel {
        val json = open(value, id)
        val rows = json.getJSONObject("templates")
        require(json.keys().asSequence().toSet() == if (json.has("calibration")) setOf("version","templates","calibration") else setOf("version","templates"))
        require(rows.keys().asSequence().toSet() == LabGesture.entries.map { it.name }.toSet())
        return PhysicalTemplateModel(json.getInt("version"), LabGesture.entries.associateWith { gesture ->
            val samples = rows.getJSONArray(gesture.name)
            require(samples.length() == 96)
            ImuFeature((0..95).map(samples::getDouble))
        }, json.optJSONObject("calibration")?.let(::decodeCalibration).also {
            require(!json.has("calibration") || it != null)
        })
    }
    private fun calibrationJson(calibration: PhysicalImuCalibration): JSONObject = JSONObject()
            .put("version", 1)
            .put("gyro", JSONArray(calibration.gyroBias))
            .put("gravity", JSONArray(calibration.gravity))
            .put("intervalMs", calibration.intervalMs)

    private fun publish(editor: SharedPreferences.Editor, authorize: ((() -> Unit) -> Boolean)?): Boolean =
        if (authorize == null) editor.commit() else authorize { editor.apply() }

    internal fun saveCalibration(calibration: PhysicalImuCalibration, authorize: ((() -> Unit) -> Boolean)? = null): Boolean =
        synchronized(storeLock) {
            val sealed = seal(calibrationJson(calibration), "$id/calibration/1")
            publish(prefs.edit().putString("stationary_calibration", sealed), authorize)
        }

    internal fun readCalibration(): PhysicalImuCalibration? {
        val stored = prefs.getString("stationary_calibration", null) ?: return null
        return decodeCalibration(open(stored, "$id/calibration/1"))
    }
    private fun decodeCalibration(json: JSONObject): PhysicalImuCalibration {
        require(json.keys().asSequence().toSet() == setOf("version","gyro","gravity","intervalMs") && json.getInt("version") == 1)
        fun axes(name: String): List<Double> {
            val array = json.getJSONArray(name)
            require(array.length() == 3)
            return (0..2).map(array::getDouble)
        }
        return PhysicalImuCalibration(axes("gyro"), axes("gravity"), json.getDouble("intervalMs"))
    }
    fun read():PhysicalTemplateModel?=prefs.getString("active",null)?.let(::decode)
    internal fun save(m: PhysicalTemplateModel, authorize: ((() -> Unit) -> Boolean)? = null): Boolean = synchronized(storeLock) {
        val current = read()
        require(current?.version != Int.MAX_VALUE && m.version == (current?.version ?: 0) + 1)
        publish(prefs.edit().putString("previous", prefs.getString("active", null)).putString("active", encode(m)), authorize)
    }
    internal fun rollback(authorize: ((() -> Unit) -> Boolean)? = null): Boolean = synchronized(storeLock) {
        val previous = prefs.getString("previous", null) ?: return@synchronized false
        decode(previous)
        publish(prefs.edit().putString("active", previous).remove("previous"), authorize)
    }

    private companion object {
        val storeLock = Any()
    }
}
