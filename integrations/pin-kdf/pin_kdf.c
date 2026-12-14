#include <jni.h>
#include <openssl/crypto.h>
#include <openssl/evp.h>

/* The only native operation is the library's standard PBKDF2-HMAC-SHA256.
 * Preserve the existing 6 ASCII digits, 32-byte salt, 210000 rounds and 32-byte key.
 * Never keep a PIN, salt, derived key or native context between invocations. */
static void fail(JNIEnv *env, const char *type, const char *message) {
    if ((*env)->ExceptionCheck(env)) return;
    jclass cls = (*env)->FindClass(env, type);
    if (cls != NULL) (*env)->ThrowNew(env, cls, message);
}

JNIEXPORT jbyteArray JNICALL
Java_br_com_mundomagia_app_NativePinKdf_deriveNative(JNIEnv *env, jclass ignored,
                                                     jcharArray pin, jbyteArray salt) {
    (void)ignored;
    jchar chars[6] = {0};
    char password[6] = {0};
    unsigned char salt_bytes[32] = {0}, derived[32] = {0};
    jbyteArray result = NULL;
    if (pin == NULL || salt == NULL || (*env)->GetArrayLength(env, pin) != 6 ||
        (*env)->GetArrayLength(env, salt) != 32) {
        fail(env, "java/lang/IllegalArgumentException", "Invalid PIN KDF input");
        goto cleanup;
    }
    (*env)->GetCharArrayRegion(env, pin, 0, 6, chars);
    if ((*env)->ExceptionCheck(env)) goto cleanup;
    for (int i = 0; i < 6; ++i) {
        if (chars[i] < '0' || chars[i] > '9') {
            fail(env, "java/lang/IllegalArgumentException", "Invalid PIN KDF input");
            goto cleanup;
        }
        password[i] = (char)chars[i];
    }
    (*env)->GetByteArrayRegion(env, salt, 0, 32, (jbyte *)salt_bytes);
    if ((*env)->ExceptionCheck(env)) goto cleanup;
    if (PKCS5_PBKDF2_HMAC(password, 6, salt_bytes, 32, 210000, EVP_sha256(),
                          32, derived) != 1) {
        fail(env, "java/security/GeneralSecurityException", "PIN derivation failed");
        goto cleanup;
    }
    result = (*env)->NewByteArray(env, 32);
    if (result != NULL) (*env)->SetByteArrayRegion(env, result, 0, 32, (const jbyte *)derived);
cleanup:
    OPENSSL_cleanse(chars, sizeof chars);
    OPENSSL_cleanse(password, sizeof password);
    OPENSSL_cleanse(salt_bytes, sizeof salt_bytes);
    OPENSSL_cleanse(derived, sizeof derived);
    return result;
}
