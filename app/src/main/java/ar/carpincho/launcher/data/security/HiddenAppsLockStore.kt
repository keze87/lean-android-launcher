/**
 * Qué hace: Almacena localmente (sin guardar PIN ni datos biométricos) si Apps ocultas requiere desbloqueo con la seguridad del dispositivo.
 * Cómo se usa: Instanciar HiddenAppsLockStore(context) desde SettingsActivity para leer o cambiar el flag de protección.
 */
package ar.carpincho.launcher.data.security

import android.content.Context

interface LockStorage {
    fun getBoolean(key: String, defaultValue: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)
}

class SharedPreferencesLockStorage(context: Context) : LockStorage {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun getBoolean(key: String, defaultValue: Boolean): Boolean =
        prefs.getBoolean(key, defaultValue)

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    private companion object {
        const val PREFS_NAME = "hidden_apps_lock_prefs"
    }
}

class HiddenAppsLockStore(private val storage: LockStorage) {

    constructor(context: Context) : this(SharedPreferencesLockStorage(context))

    fun isLockEnabled(): Boolean =
        storage.getBoolean(KEY_DEVICE_LOCK_ENABLED, false)

    fun setLockEnabled(enabled: Boolean) {
        storage.putBoolean(KEY_DEVICE_LOCK_ENABLED, enabled)
    }

    private companion object {
        const val KEY_DEVICE_LOCK_ENABLED = "device_auth_lock_enabled"
    }
}
