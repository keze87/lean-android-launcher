/**
 * Qué hace: Descubre las aplicaciones instaladas en Android, las lanza por ComponentName y abre ajustes del sistema.
 * Cómo se usa: Llamar a loadInstalledApps desde corrutinas de IO; launchApp y openAppSettings desde interacciones de usuario.
 */
package ar.carpincho.launcher.data.apps

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import ar.carpincho.launcher.domain.model.AppShortcutItem
import ar.carpincho.launcher.domain.model.InstalledApp
import ar.carpincho.launcher.domain.search.AppSearchEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

enum class PackageCallbackEvent {
    PACKAGE_ADDED,
    PACKAGE_REMOVED,
    PACKAGE_CHANGED,
    PACKAGES_AVAILABLE,
    PACKAGES_UNAVAILABLE,
    PACKAGES_SUSPENDED,
    PACKAGES_UNSUSPENDED,
    SHORTCUTS_CHANGED
}

sealed interface AppLaunchResult {
    data object Launched : AppLaunchResult
    data class Failed(val message: String) : AppLaunchResult
}

data class RawActivityEntry(
    val packageName: String,
    val className: String,
    val label: String,
    val enabled: Boolean = true,
    val lastUpdateTime: Long = 0L
)

private const val MAX_SHORTCUT_CACHE_PACKAGES = 64

/**
 * Caché acotada de atajos por paquete para evitar mutar estado global estático entre pruebas o instancias.
 */
class AppShortcutsCache(private val maxEntries: Int = MAX_SHORTCUT_CACHE_PACKAGES) {
    private val entries = object : LinkedHashMap<String, List<AppShortcutItem>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<AppShortcutItem>>?): Boolean =
            size > maxEntries
    }

    fun get(packageName: String): List<AppShortcutItem>? = synchronized(entries) { entries[packageName] }

    fun put(packageName: String, shortcuts: List<AppShortcutItem>) {
        synchronized(entries) {
            entries[packageName] = shortcuts
        }
    }

    fun invalidate(packageName: String? = null) {
        synchronized(entries) {
            if (packageName == null) {
                entries.clear()
            } else {
                entries.remove(packageName)
            }
        }
    }
}

class AppRepository(
    private val shortcutsCache: AppShortcutsCache = AppShortcutsCache()
) {

    suspend fun loadInstalledApps(context: Context): List<InstalledApp> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val selfPkg = context.packageName
        val entries = mutableListOf<RawActivityEntry>()
        val updateTimeCache = HashMap<String, Long>()

        // Usamos LauncherApps como fuente principal (compatible con perfiles y estado real de actividades)
        val launcherApps = context.getSystemService(LauncherApps::class.java)
        if (launcherApps != null) {
            try {
                launcherApps.getActivityList(null, Process.myUserHandle()).forEach { info ->
                    val comp = info.componentName
                    val pkg = comp.packageName
                    val cls = comp.className
                    val label = runCatching { info.label?.toString().orEmpty() }.getOrDefault(pkg)
                    val updateTime = getCachedUpdateTime(pkg, updateTimeCache) {
                        runCatching { getPackageLastUpdateTime(pm, it) }.getOrDefault(0L)
                    }
                    entries += RawActivityEntry(
                        packageName = pkg,
                        className = cls,
                        label = label,
                        enabled = info.applicationInfo?.enabled ?: true,
                        lastUpdateTime = updateTime
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Caemos al fallback de PackageManager si LauncherApps falla puntualmente
            }
        }

        if (entries.isEmpty()) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            try {
                for (ri in queryActivitiesCompat(pm, intent)) {
                    val activityInfo = ri.activityInfo ?: continue
                    val pkg = activityInfo.packageName ?: continue
                    val cls = activityInfo.name ?: continue
                    val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
                    val updateTime = getCachedUpdateTime(pkg, updateTimeCache) {
                        runCatching { getPackageLastUpdateTime(pm, it) }.getOrDefault(0L)
                    }
                    entries += RawActivityEntry(
                        packageName = pkg,
                        className = cls,
                        label = label,
                        enabled = activityInfo.enabled && activityInfo.applicationInfo.enabled,
                        lastUpdateTime = updateTime
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Devolvemos lo recolectado si PackageManager falla puntualmente
            }
        }

        val activeLocale = runCatching { context.resources.configuration.locales.get(0) }.getOrNull()
            ?: Locale.getDefault()
        buildAppsFromActivities(entries, selfPackage = selfPkg, locale = activeLocale)
    }

    suspend fun loadAppShortcuts(
        context: Context,
        packageName: String,
        cache: AppShortcutsCache = shortcutsCache
    ): List<AppShortcutItem> =
        withContext(Dispatchers.IO) {
            if (packageName.isBlank()) {
                return@withContext emptyList()
            }
            val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return@withContext emptyList()
            if (!runCatching { launcherApps.hasShortcutHostPermission() }.getOrDefault(false)) {
                return@withContext emptyList()
            }
            val query = LauncherApps.ShortcutQuery().apply {
                setPackage(packageName)
                setQueryFlags(
                    LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or
                        LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED
                )
            }
            loadAppShortcutsWithCache(packageName, cache = cache) {
                launcherApps.getShortcuts(query, Process.myUserHandle())
                    .orEmpty()
                    .filter { it.isEnabled }
                    .take(5)
                    .map { info ->
                        AppShortcutItem(
                            id = info.id,
                            packageName = info.`package`,
                            shortLabel = info.shortLabel?.toString().orEmpty(),
                            longLabel = info.longLabel?.toString().orEmpty()
                        )
                    }
            }
        }

    fun launchShortcut(context: Context, packageName: String, shortcutId: String): Boolean {
        val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return false
        return runCatching {
            launcherApps.startShortcut(packageName, shortcutId, null, null, Process.myUserHandle())
            true
        }.getOrDefault(false)
    }

    fun registerLauncherAppsCallback(
        context: Context,
        shortcutsCache: AppShortcutsCache = this.shortcutsCache,
        onShortcutsUpdated: (String) -> Unit = {},
        onPackagesUpdated: (List<String>) -> Unit
    ): LauncherApps.Callback? {
        val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return null
        val myUser = Process.myUserHandle()
        val callback = object : LauncherApps.Callback() {
            private fun singlePackageList(packageName: String?): List<String> =
                packageName?.trim()?.takeIf { it.isNotEmpty() }?.let(::listOf) ?: emptyList()

            override fun onPackageRemoved(packageName: String?, user: UserHandle?) {
                if (!isCurrentUserCallback(user, myUser)) return
                shortcutsCache.invalidate(packageName)
                if (shouldRefreshAppsOnEvent(PackageCallbackEvent.PACKAGE_REMOVED)) {
                    onPackagesUpdated(singlePackageList(packageName))
                }
            }
            override fun onPackageAdded(packageName: String?, user: UserHandle?) {
                if (!isCurrentUserCallback(user, myUser)) return
                shortcutsCache.invalidate(packageName)
                if (shouldRefreshAppsOnEvent(PackageCallbackEvent.PACKAGE_ADDED)) {
                    onPackagesUpdated(singlePackageList(packageName))
                }
            }
            override fun onPackageChanged(packageName: String?, user: UserHandle?) {
                if (!isCurrentUserCallback(user, myUser)) return
                shortcutsCache.invalidate(packageName)
                if (shouldRefreshAppsOnEvent(PackageCallbackEvent.PACKAGE_CHANGED)) {
                    onPackagesUpdated(singlePackageList(packageName))
                }
            }
            override fun onPackagesAvailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) {
                if (!isCurrentUserCallback(user, myUser)) return
                val affected = extractAffectedPackages(packageNames)
                affected.forEach { shortcutsCache.invalidate(it) }
                if (shouldRefreshAppsOnEvent(PackageCallbackEvent.PACKAGES_AVAILABLE)) {
                    onPackagesUpdated(affected)
                }
            }
            override fun onPackagesUnavailable(packageNames: Array<out String>?, user: UserHandle?, replacing: Boolean) {
                if (!isCurrentUserCallback(user, myUser)) return
                val affected = extractAffectedPackages(packageNames)
                affected.forEach { shortcutsCache.invalidate(it) }
                if (shouldRefreshAppsOnEvent(PackageCallbackEvent.PACKAGES_UNAVAILABLE)) {
                    onPackagesUpdated(affected)
                }
            }
            override fun onPackagesSuspended(packageNames: Array<out String>?, user: UserHandle?) {
                if (!isCurrentUserCallback(user, myUser)) return
                val affected = extractAffectedPackages(packageNames)
                if (shouldRefreshAppsOnEvent(PackageCallbackEvent.PACKAGES_SUSPENDED)) {
                    onPackagesUpdated(affected)
                }
            }
            override fun onPackagesUnsuspended(packageNames: Array<out String>?, user: UserHandle?) {
                if (!isCurrentUserCallback(user, myUser)) return
                val affected = extractAffectedPackages(packageNames)
                if (shouldRefreshAppsOnEvent(PackageCallbackEvent.PACKAGES_UNSUSPENDED)) {
                    onPackagesUpdated(affected)
                }
            }
            override fun onShortcutsChanged(
                packageName: String,
                shortcuts: MutableList<android.content.pm.ShortcutInfo>,
                user: UserHandle
            ) {
                if (!isCurrentUserCallback(user, myUser)) return
                shortcutsCache.invalidate(packageName)
                if (shouldRefreshAppsOnEvent(PackageCallbackEvent.SHORTCUTS_CHANGED)) {
                    onPackagesUpdated(singlePackageList(packageName))
                } else {
                    onShortcutsUpdated(packageName)
                }
            }
        }
        return runCatching {
            launcherApps.registerCallback(callback, Handler(Looper.getMainLooper()))
            callback
        }.getOrNull()
    }

    fun unregisterLauncherAppsCallback(context: Context, callback: LauncherApps.Callback?) {
        if (callback == null) return
        val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return
        try {
            launcherApps.unregisterCallback(callback)
        } catch (_: Throwable) {}
    }

    fun launchApp(context: Context, componentKey: String, label: String): AppLaunchResult {
        val pm = context.packageManager
        val pkg = componentKey.substringBefore('/')
        val resolvedComponent = resolveComponentParts(componentKey)?.let { (p, c) -> ComponentName(p, c) }

        if (resolvedComponent != null) {
            val launcherApps = context.getSystemService(LauncherApps::class.java)
            if (launcherApps != null) {
                val launchedViaLauncherApps = runCatching {
                    launcherApps.startMainActivity(resolvedComponent, Process.myUserHandle(), null, null)
                    true
                }.getOrDefault(false)
                if (launchedViaLauncherApps) {
                    return AppLaunchResult.Launched
                }
            }
        }

        val explicitIntent = resolvedComponent?.let { comp ->
            Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                component = comp
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
        }

        val fallbackIntent = runCatching {
            pm.getLaunchIntentForPackage(pkg)
        }.getOrNull()?.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val candidates = listOfNotNull(explicitIntent, fallbackIntent)
        if (candidates.isEmpty()) {
            return AppLaunchResult.Failed("No se encontró actividad de inicio para $label")
        }

        for (intent in candidates) {
            try {
                context.startActivity(intent)
                return AppLaunchResult.Launched
            } catch (_: ActivityNotFoundException) {
                continue
            } catch (_: SecurityException) {
                continue
            } catch (_: Exception) {
                continue
            }
        }
        return AppLaunchResult.Failed("No se pudo abrir $label")
    }

    companion object {
        private val defaultShortcutsCache = AppShortcutsCache()

        fun shouldRefreshAppsOnEvent(event: PackageCallbackEvent): Boolean =
            event != PackageCallbackEvent.SHORTCUTS_CHANGED

        fun extractAffectedPackages(packageNames: Array<out String>?): List<String> =
            packageNames.orEmpty()
                .asSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .toList()

        fun getCachedUpdateTime(
            packageName: String,
            cache: MutableMap<String, Long>,
            loader: (String) -> Long
        ): Long = cache.getOrPut(packageName) { loader(packageName) }

        fun invalidateShortcutsCache(
            packageName: String? = null,
            cache: AppShortcutsCache = defaultShortcutsCache
        ) {
            cache.invalidate(packageName)
        }

        fun buildAppsFromActivities(
            entries: List<RawActivityEntry>,
            selfPackage: String,
            locale: Locale = Locale.getDefault()
        ): List<InstalledApp> {
            val appsMap = linkedMapOf<String, InstalledApp>()
            for (entry in entries) {
                if (entry.packageName.isBlank() || entry.className.isBlank()) continue
                if (entry.packageName == selfPackage) continue
                if (!entry.enabled) continue

                val componentKey = "${entry.packageName}/${entry.className}"
                if (appsMap.containsKey(componentKey)) continue

                val cleanLabel = entry.label.trim().ifEmpty { entry.packageName }
                appsMap[componentKey] = InstalledApp(
                    componentKey = componentKey,
                    packageName = entry.packageName,
                    className = entry.className,
                    label = cleanLabel,
                    normalizedLabel = AppSearchEngine.normalizeText(cleanLabel),
                    lastUpdateTime = entry.lastUpdateTime
                )
            }

            val collator = Collator.getInstance(locale).apply {
                strength = Collator.PRIMARY
            }
            return appsMap.values.sortedWith { a, b ->
                val byLabel = collator.compare(a.label, b.label)
                if (byLabel != 0) byLabel else a.componentKey.compareTo(b.componentKey)
            }
        }

        internal fun isCurrentUserCallback(user: Any?, myUser: Any?): Boolean =
            user == null || user == myUser

        internal suspend fun loadAppShortcutsWithCache(
            packageName: String,
            cache: AppShortcutsCache = defaultShortcutsCache,
            fetch: suspend () -> List<AppShortcutItem>
        ): List<AppShortcutItem> {
            cache.get(packageName)?.let { return it }
            return try {
                val loaded = fetch()
                cache.put(packageName, loaded)
                loaded
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // No cacheamos lista vacía ante fallos transitorios de IPC para permitir reintentos
                emptyList()
            }
        }

        internal fun resolveComponentParts(componentKey: String): Pair<String, String>? {
            val slash = componentKey.indexOf('/')
            if (slash <= 0 || slash >= componentKey.lastIndex) return null
            val pkg = componentKey.substring(0, slash).trim()
            val cls = componentKey.substring(slash + 1).trim()
            if (pkg.isEmpty() || cls.isEmpty()) return null
            return pkg to cls
        }

        fun openAppSettings(context: Context, packageName: String): Boolean {
            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return runCatching {
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }

        fun openDefaultLauncherSettings(context: Context): Boolean {
            val candidates = listOf(
                Intent(Settings.ACTION_HOME_SETTINGS),
                Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
                Intent(Settings.ACTION_SETTINGS)
            )
            for (intent in candidates) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (runCatching { context.startActivity(intent); true }.getOrDefault(false)) {
                    return true
                }
            }
            return false
        }

        private fun queryActivitiesCompat(pm: PackageManager, intent: Intent): List<ResolveInfo> =
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))

        private fun getPackageLastUpdateTime(pm: PackageManager, packageName: String): Long =
            pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0L)).lastUpdateTime
    }
}
