/**
 * Qué hace: Observa en forma reactiva preferencias del sistema (low-RAM, ahorro de batería, escala de animaciones,
 * contraste del sistema y texto en alto contraste) para adaptar los efectos de cristal líquido y las animaciones.
 * Cómo se usa: Llamar a rememberSystemEffectsState(context) en LauncherRoot/Settings y proveer LocalReducedGlassEffects,
 * LocalReducedMotion y LocalHighContrastText.
 */
package ar.carpincho.launcher.ui.components

import android.app.ActivityManager
import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.content.ContextCompat

/**
 * Indica si conviene reducir animaciones y transiciones (escala de animador en 0 o ahorro de batería).
 */
val LocalReducedMotion = staticCompositionLocalOf { false }

/**
 * Indica si el usuario activó el texto de alto contraste en Accesibilidad del sistema.
 */
val LocalHighContrastText = staticCompositionLocalOf { false }

private const val HIGH_TEXT_CONTRAST_SETTINGS_KEY = "high_text_contrast_enabled"

@Immutable
data class SystemEffectsState(
    val isLowRam: Boolean,
    val isPowerSaveMode: Boolean,
    val animatorDurationScale: Float,
    val systemColorContrast: Float,
    val isHighContrastTextEnabled: Boolean
) {
    fun reducedGlass(userReduceGlass: Boolean): Boolean =
        resolveReducedGlassEffects(
            userReduceGlass = userReduceGlass,
            isLowRam = isLowRam,
            isPowerSaveMode = isPowerSaveMode,
            isHighContrastText = isHighContrastTextEnabled,
            systemColorContrast = systemColorContrast
        )

    val reducedMotion: Boolean
        get() = resolveReducedMotion(
            animatorDurationScale = animatorDurationScale,
            isPowerSaveMode = isPowerSaveMode
        )
}

fun resolveReducedGlassEffects(
    userReduceGlass: Boolean,
    isLowRam: Boolean,
    isPowerSaveMode: Boolean,
    isHighContrastText: Boolean,
    systemColorContrast: Float = 0f
): Boolean = userReduceGlass ||
    isLowRam ||
    isPowerSaveMode ||
    isHighContrastText ||
    systemColorContrast >= 0.5f

fun resolveReducedMotion(
    animatorDurationScale: Float,
    isPowerSaveMode: Boolean
): Boolean = animatorDurationScale <= 0f || isPowerSaveMode

private fun readAnimatorScale(context: Context): Float = runCatching {
    Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
}.getOrDefault(1f)

private fun readSystemColorContrast(context: Context): Float {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return 0f
    val uiMode = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager ?: return 0f
    return runCatching { uiMode.contrast }.getOrDefault(0f)
}

private fun readHighContrastTextEnabled(context: Context): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        if (am != null) {
            return runCatching { am.isHighContrastTextEnabled }.getOrDefault(false)
        }
    }
    return runCatching {
        Settings.Secure.getInt(context.contentResolver, HIGH_TEXT_CONTRAST_SETTINGS_KEY, 0) == 1
    }.getOrDefault(false)
}

@Composable
fun rememberSystemEffectsState(context: Context): SystemEffectsState {
    val appContext = remember(context) { context.applicationContext }
    val isLowRam = remember(appContext) {
        (appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true
    }
    val powerManager = remember(appContext) {
        appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    }

    var isPowerSave by remember(powerManager) {
        mutableStateOf(powerManager?.isPowerSaveMode == true)
    }
    var animatorScale by remember(appContext) {
        mutableFloatStateOf(readAnimatorScale(appContext))
    }
    var systemContrast by remember(appContext) {
        mutableFloatStateOf(readSystemColorContrast(appContext))
    }
    var highContrastText by remember(appContext) {
        mutableStateOf(readHighContrastTextEnabled(appContext))
    }

    DisposableEffect(appContext, powerManager) {
        val mainHandler = Handler(Looper.getMainLooper())
        val powerReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                isPowerSave = powerManager?.isPowerSaveMode == true
            }
        }
        val animatorObserver = object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean) {
                animatorScale = readAnimatorScale(appContext)
            }
        }

        val powerFilter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        ContextCompat.registerReceiver(
            appContext,
            powerReceiver,
            powerFilter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        try {
            val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
            appContext.contentResolver.registerContentObserver(uri, false, animatorObserver)
        } catch (_: Throwable) {}

        val uiModeManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            appContext.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        } else null
        val contrastListener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && uiModeManager != null) {
            UiModeManager.ContrastChangeListener { newContrast ->
                systemContrast = newContrast
            }.also { listener ->
                try {
                    uiModeManager.addContrastChangeListener(ContextCompat.getMainExecutor(appContext), listener)
                } catch (_: Throwable) {}
            }
        } else null

        val accessibilityManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            appContext.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        } else null
        val highContrastApi36Listener = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && accessibilityManager != null) {
            AccessibilityManager.HighContrastTextStateChangeListener { enabled ->
                highContrastText = enabled
            }.also { listener ->
                try {
                    accessibilityManager.addHighContrastTextStateChangeListener(
                        ContextCompat.getMainExecutor(appContext),
                        listener
                    )
                } catch (_: Throwable) {}
            }
        } else null
        val highContrastSettingsObserver = if (highContrastApi36Listener == null) {
            object : ContentObserver(mainHandler) {
                override fun onChange(selfChange: Boolean) {
                    highContrastText = readHighContrastTextEnabled(appContext)
                }
            }.also { observer ->
                try {
                    val uri = Settings.Secure.getUriFor(HIGH_TEXT_CONTRAST_SETTINGS_KEY)
                    appContext.contentResolver.registerContentObserver(uri, false, observer)
                } catch (_: Throwable) {}
            }
        } else null

        onDispose {
            try {
                appContext.unregisterReceiver(powerReceiver)
            } catch (_: Throwable) {}
            try {
                appContext.contentResolver.unregisterContentObserver(animatorObserver)
            } catch (_: Throwable) {}
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && uiModeManager != null && contrastListener != null) {
                try {
                    uiModeManager.removeContrastChangeListener(contrastListener)
                } catch (_: Throwable) {}
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA && accessibilityManager != null && highContrastApi36Listener != null) {
                try {
                    accessibilityManager.removeHighContrastTextStateChangeListener(highContrastApi36Listener)
                } catch (_: Throwable) {}
            }
            if (highContrastSettingsObserver != null) {
                try {
                    appContext.contentResolver.unregisterContentObserver(highContrastSettingsObserver)
                } catch (_: Throwable) {}
            }
        }
    }

    return SystemEffectsState(
        isLowRam = isLowRam,
        isPowerSaveMode = isPowerSave,
        animatorDurationScale = animatorScale,
        systemColorContrast = systemContrast,
        isHighContrastTextEnabled = highContrastText
    )
}
