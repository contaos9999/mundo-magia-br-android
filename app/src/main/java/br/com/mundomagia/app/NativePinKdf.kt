package br.com.mundomagia.app

/** Standard PBKDF2-HMAC-SHA256 through the source-pinned native library.
 * No fallback, cached derived key or successful authorization on load failure. */
internal object NativePinKdf {
    init { System.loadLibrary("mmb_pin_kdf") }
    @JvmStatic private external fun deriveNative(pin: CharArray, salt: ByteArray): ByteArray
    fun derive(pin: CharArray, salt: ByteArray): ByteArray = deriveNative(pin, salt).also { check(it.size == 32) }
}
