package com.kinvault.app

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

private const val ALLOWED = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

/** Asks for fingerprint / face / PIN. Returns false if cancelled or no screen lock is set. */
suspend fun FragmentActivity.authenticate(title: String = "Confirm it's you"): Boolean = suspendCancellableCoroutine { cont ->
    if (BiometricManager.from(this).canAuthenticate(ALLOWED) != BiometricManager.BIOMETRIC_SUCCESS) { cont.resume(false); return@suspendCancellableCoroutine }
    val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { if (cont.isActive) cont.resume(true) }
        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { if (cont.isActive) cont.resume(false) }
    })
    prompt.authenticate(
        BiometricPrompt.PromptInfo.Builder().setTitle(title).setSubtitle("Kinvault holds private information")
            .setAllowedAuthenticators(ALLOWED).build(),
    )
    cont.invokeOnCancellation { prompt.cancelAuthentication() }
}
