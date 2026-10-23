package com.recora.app.ui.components

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

private val allowedAuthenticators =
    BiometricManager.Authenticators.BIOMETRIC_WEAK or
        BiometricManager.Authenticators.DEVICE_CREDENTIAL

/** True when the device has a usable biometric or PIN/pattern/password credential. */
fun canUseBiometricOrDeviceCredential(context: Context): Boolean =
    BiometricManager.from(context).canAuthenticate(allowedAuthenticators) ==
        BiometricManager.BIOMETRIC_SUCCESS

/**
 * Shows the system biometric + device-credential prompt. The callback is kept
 * current so state changes between recompositions are not lost.
 */
@Composable
fun rememberBiometricPrompt(onSuccess: () -> Unit): (String) -> Unit {
    val activity = LocalContext.current.findFragmentActivity()
    val currentOnSuccess by rememberUpdatedState(onSuccess)

    return remember(activity) {
        { title ->
            if (activity != null) {
                val prompt = BiometricPrompt(
                    activity,
                    ContextCompat.getMainExecutor(activity),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(
                            result: BiometricPrompt.AuthenticationResult
                        ) {
                            currentOnSuccess()
                        }
                    }
                )
                prompt.authenticate(
                    BiometricPrompt.PromptInfo.Builder()
                        .setTitle(title)
                        .setAllowedAuthenticators(allowedAuthenticators)
                        .build()
                )
            }
        }
    }
}

private fun Context.findFragmentActivity(): FragmentActivity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is FragmentActivity) return current
        current = current.baseContext
    }
    return current as? FragmentActivity
}
