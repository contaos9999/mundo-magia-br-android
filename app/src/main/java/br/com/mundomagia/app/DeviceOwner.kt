package br.com.mundomagia.app

import android.app.KeyguardManager
import android.content.Context
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.withResumed
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal enum class DeviceOwnerAnswer(val message: String) {
    CONFIRMED(""),
    REFUSED("Não foi confirmado. Nada mudou."),
    NO_LOCK("Este celular não tem bloqueio de tela. Um adulto pode criar um nas configurações do celular."),
}

/** Asks the phone itself, with its fingerprint, face or screen lock. The application never sees or keeps any of them. */
internal fun interface DeviceOwner { suspend fun confirm(reason: String): DeviceOwnerAnswer }

/** Without a real check nothing is confirmed. */
internal val LocalDeviceOwner = staticCompositionLocalOf { DeviceOwner { DeviceOwnerAnswer.REFUSED } }

internal class AndroidDeviceOwner(private val context: Context) : DeviceOwner {
    override suspend fun confirm(reason: String): DeviceOwnerAnswer = withContext(Dispatchers.Main.immediate) {
        if (context.getSystemService(KeyguardManager::class.java)?.isDeviceSecure != true) return@withContext DeviceOwnerAnswer.NO_LOCK
        val answer = suspendCancellableCoroutine { waiting ->
            val cancel = CancellationSignal()
            fun answer(value: DeviceOwnerAnswer) { if (waiting.isActive) waiting.resume(value) }
            waiting.invokeOnCancellation { cancel.cancel() }
            try {
                BiometricPrompt.Builder(context).setTitle("Um adulto confirma").setSubtitle(reason)
                    .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL).build()
                    .authenticate(cancel, context.mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = answer(DeviceOwnerAnswer.CONFIRMED)
                        override fun onAuthenticationError(code: Int, message: CharSequence) = answer(DeviceOwnerAnswer.REFUSED)
                    })
            } catch (_: RuntimeException) { answer(DeviceOwnerAnswer.REFUSED) }
        }
        // The lock screen may still be closing: what comes next needs the page back in front.
        (context as? LifecycleOwner)?.let { withTimeoutOrNull(3_000) { it.withResumed { } } }
        answer
    }
}
