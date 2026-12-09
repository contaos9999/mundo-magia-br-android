package br.com.mundomagia.app

/** Probe-only native acceleration. No fallback in the enabled build: an
 * unavailable native library cannot be treated as a successful PIN check. */
internal object NativePinKdf {
    init { System.loadLibrary("mmb_pin_kdf") }
    @JvmStatic private external fun deriveNative(pin: CharArray, salt: ByteArray): ByteArray
    fun derive(pin: CharArray, salt: ByteArray): ByteArray = deriveNative(pin, salt).also { check(it.size == 32) }
}
