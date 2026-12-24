// Qué hace: Gestiona el idioma por-app usando LocaleManager nativo de Android 13+ (minSdk = 33).
// Cómo se usa: Llamado desde el selector de idioma en Ajustes para leer o actualizar el idioma activo.
package ar.carpincho.launcher.ui.settings

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList

enum class AppLanguageOption(val tag: String?) {
    SYSTEM(null),
    ENGLISH("en"),
    SPANISH("es")
}

object AppLanguageManager {

    fun currentOption(context: Context): AppLanguageOption {
        val localeManager = context.getSystemService(LocaleManager::class.java) ?: return AppLanguageOption.SYSTEM
        val locales = localeManager.applicationLocales
        if (locales.isEmpty) return AppLanguageOption.SYSTEM
        val language = locales.get(0)?.language.orEmpty()
        return when {
            language.startsWith("es", ignoreCase = true) -> AppLanguageOption.SPANISH
            language.startsWith("en", ignoreCase = true) -> AppLanguageOption.ENGLISH
            else -> AppLanguageOption.SYSTEM
        }
    }

    fun applyOption(context: Context, option: AppLanguageOption) {
        val localeManager = context.getSystemService(LocaleManager::class.java) ?: return
        val localeList = if (option.tag == null) {
            LocaleList.getEmptyLocaleList()
        } else {
            LocaleList.forLanguageTags(option.tag)
        }
        localeManager.applicationLocales = localeList
    }
}
