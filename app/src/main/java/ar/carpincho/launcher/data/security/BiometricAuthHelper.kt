/**
 * Qué hace: Delega la verificación de identidad al bloqueo nativo del dispositivo (huella, rostro, PIN o patrón) mediante AndroidX Biometric.
 * Cómo se usa: Llamar canAuthenticateWithDevice(context), buildDeviceRequest(...) y handleAuthenticationResult(...) desde SettingsActivity.
 */
package ar.carpincho.launcher.data.security

import android.content.Context
import androidx.biometric.AuthenticationRequest
import androidx.biometric.AuthenticationResult
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt

object BiometricAuthHelper {

    fun allowedDeviceAuthenticators(): Int =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun canAuthenticateWithDevice(context: Context): Boolean {
        val authenticators = allowedDeviceAuthenticators()
        return BiometricManager.from(context).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun buildDeviceRequest(title: String, subtitle: String): AuthenticationRequest =
        AuthenticationRequest.biometricRequest(
            title,
            AuthenticationRequest.Biometric.Fallback.DeviceCredential
        ) {
            setSubtitle(subtitle)
        }

    fun handleAuthenticationResult(
        result: AuthenticationResult,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        when {
            result.isSuccess() -> onSuccess()
            result.isError() -> {
                val err = result.error() ?: return
                val isCancel = err.errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    err.errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    err.errorCode == BiometricPrompt.ERROR_CANCELED
                if (!isCancel) {
                    onError(err.errString.toString().ifBlank { "No se pudo verificar tu identidad" })
                }
            }
        }
    }
}
