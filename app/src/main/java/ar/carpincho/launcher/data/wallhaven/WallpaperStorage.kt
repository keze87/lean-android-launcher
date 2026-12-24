/**
 * Qué hace: Descarga, valida (BitmapFactory.inJustDecodeBounds), importa y administra wallpapers locales en filesDir/wallpapers.
 * Cómo se usa: Llamar a saveFromUrl, importFromUri, listSaved, delete e isWallpaperUriAccessible desde corrutinas.
 */
package ar.carpincho.launcher.data.wallhaven

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.core.net.toUri
import ar.carpincho.launcher.data.network.CarpinchoHttpClient
import ar.carpincho.launcher.data.network.CarpinchoHttpClient.awaitResponse
import ar.carpincho.launcher.domain.model.SavedWallpaperItem
import ar.carpincho.launcher.domain.model.WallpaperSaveResult
import coil3.SingletonImageLoader
import coil3.annotation.ExperimentalCoilApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import okhttp3.Request
import okhttp3.Response

internal fun resolveAllowedWallpaperRedirect(baseUrl: String, locationHeader: String): String =
    CarpinchoHttpClient.resolveAllowedRedirect(
        baseUrl = baseUrl,
        locationHeader = locationHeader,
        allowedHosts = ALLOWED_WALLHAVEN_HOSTS
    )

private val ALLOWED_IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")
private val ALLOWED_WALLHAVEN_HOSTS = setOf("wallhaven.cc", "w.wallhaven.cc", "th.wallhaven.cc")
private const val MAX_WALLPAPER_BYTES = 25L * 1024L * 1024L
private const val MIN_FREE_SPACE_BYTES = 32L * 1024L * 1024L
private const val IMPORT_PREFIX = "import-"
private const val ORPHAN_TMP_PREFIX = "wallpaper-"
private const val ORPHAN_TMP_SUFFIX = ".tmp"

fun wallpaperFileExtension(url: String): String {
    val extension = url.substringBefore('?').substringBefore('#')
        .substringAfterLast('/')
        .substringAfterLast('.', "")
        .lowercase(Locale.ROOT)
    return extension.takeIf { it in ALLOWED_IMAGE_EXTENSIONS } ?: "jpg"
}

fun extensionFromMimeType(mimeType: String?): String? =
    when (mimeType?.lowercase(Locale.ROOT)?.substringBefore(';')?.trim()) {
        "image/jpeg", "image/jpg" -> "jpg"
        "image/png" -> "png"
        "image/webp" -> "webp"
        else -> null
    }

fun deterministicWallpaperFilename(url: String, extension: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(url.toByteArray(Charsets.UTF_8))
        .take(8)
        .joinToString("") { "%02x".format(it) }
    val safeExt = extension.lowercase(Locale.ROOT).takeIf { it in ALLOWED_IMAGE_EXTENSIONS } ?: "jpg"
    return "wh-$digest.$safeExt"
}

object WallpaperStorage {

    private data class DimensionCacheKey(
        val fileName: String,
        val fileSizeBytes: Long,
        val lastModifiedMs: Long
    )

    private const val MAX_DIMENSION_CACHE_ENTRIES = 256
    private val dimensionCache = object : LinkedHashMap<DimensionCacheKey, Pair<Int, Int>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<DimensionCacheKey, Pair<Int, Int>>?): Boolean =
            size > MAX_DIMENSION_CACHE_ENTRIES
    }

    internal fun resolveImageDimensionsCached(
        file: File,
        decoder: (File) -> Pair<Int, Int> = ::decodeImageDimensions
    ): Pair<Int, Int> {
        val key = DimensionCacheKey(
            fileName = file.name,
            fileSizeBytes = file.length(),
            lastModifiedMs = file.lastModified()
        )
        synchronized(dimensionCache) {
            dimensionCache[key]?.let { return it }
        }
        val decoded = decoder(file)
        synchronized(dimensionCache) {
            dimensionCache[key] = decoded
        }
        return decoded
    }

    private fun decodeImageDimensions(file: File): Pair<Int, Int> {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        try {
            BitmapFactory.decodeFile(file.absolutePath, bounds)
        } catch (_: Throwable) {}
        return bounds.outWidth.coerceAtLeast(0) to bounds.outHeight.coerceAtLeast(0)
    }

    data class WallpaperStorageStats(
        val savedBytes: Long = 0L,
        val cacheBytes: Long = 0L,
        val savedCount: Int = 0
    )

    const val DEFAULT_MAX_SAVED_WALLPAPERS_BYTES = 500L * 1024L * 1024L
    const val ORPHAN_TMP_MAX_AGE_MS = 60L * 60_000L

    fun shouldWarnBeforeSavingMoreWallpapers(savedBytes: Long): Boolean =
        savedBytes >= DEFAULT_MAX_SAVED_WALLPAPERS_BYTES

    fun totalSavedBytesInDir(directory: File): Long =
        listSavedInDir(directory).sumOf { it.length() }

    fun totalSavedBytes(context: Context): Long =
        totalSavedBytesInDir(directory(context))

    fun directorySizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    /**
     * Calcula bytes ocupados en caché de fondos (Coil + respuesta de Wallhaven).
     */
    fun cacheBytesIn(cacheDir: File): Long {
        val coilBytes = directorySizeBytes(File(cacheDir, "coil_cache"))
        val wallhavenJson = File(cacheDir, "wallhaven_cache.json").takeIf { it.isFile }?.length() ?: 0L
        return coilBytes + wallhavenJson
    }

    /**
     * Construye estadísticas de almacenamiento reutilizando la lista de fondos ya leída en memoria.
     */
    fun storageStatsFromSaved(
        savedItems: List<SavedWallpaperItem>,
        cacheDir: File
    ): WallpaperStorageStats = WallpaperStorageStats(
        savedBytes = savedItems.sumOf { it.fileSizeBytes },
        cacheBytes = cacheBytesIn(cacheDir),
        savedCount = savedItems.size
    )

    suspend fun storageStats(context: Context): WallpaperStorageStats = withContext(Dispatchers.IO) {
        val saved = listSaved(context)
        WallpaperStorageStats(
            savedBytes = saved.sumOf { it.length() },
            cacheBytes = cacheBytesIn(context.applicationContext.cacheDir),
            savedCount = saved.size
        )
    }

    @OptIn(ExperimentalCoilApi::class)
    suspend fun clearWallpaperCaches(context: Context) {
        val app = context.applicationContext
        val loader = SingletonImageLoader.get(app)
        loader.memoryCache?.clear()
        withContext(Dispatchers.IO) {
            try {
                loader.diskCache?.clear()
            } catch (_: Throwable) {}
            try {
                File(app.cacheDir, "wallhaven_cache.json").delete()
            } catch (_: Throwable) {}
            try {
                File(app.cacheDir, "wallhaven_cache.tmp").delete()
            } catch (_: Throwable) {}
        }
    }

    fun markUsed(file: File, nowMs: Long = System.currentTimeMillis()): Boolean =
        if (file.isFile) file.setLastModified(nowMs) else false

    fun markUsedIfLocal(uriString: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!uriString.trim().startsWith("file:", ignoreCase = true)) return false
        val path = runCatching { uriString.toUri().path }.getOrNull() ?: return false
        return markUsed(File(path), nowMs)
    }

    /**
     * Borra archivos temporales huérfanos (`wallpaper-*.tmp`) con más de maxAgeMs de antigüedad.
     */
    fun cleanupOrphanTempFilesInDir(
        directory: File,
        nowMs: Long = System.currentTimeMillis(),
        maxAgeMs: Long = ORPHAN_TMP_MAX_AGE_MS
    ): Int {
        val candidates = directory.listFiles()
            ?.filter { file ->
                file.isFile &&
                    file.name.startsWith(ORPHAN_TMP_PREFIX) &&
                    file.name.endsWith(ORPHAN_TMP_SUFFIX) &&
                    (nowMs - file.lastModified()) > maxAgeMs
            }
            .orEmpty()
        var deleted = 0
        for (file in candidates) {
            if (file.delete()) deleted++
        }
        return deleted
    }

    suspend fun cleanupOrphanTempFiles(context: Context): Int = withContext(Dispatchers.IO) {
        cleanupOrphanTempFilesInDir(directory(context))
    }

    sealed interface RedirectStep {
        data object Ok : RedirectStep
        data class Redirect(val location: String) : RedirectStep
        data class Error(val message: String) : RedirectStep
    }

    sealed interface RedirectResolution {
        data class Allowed(val finalUrl: String) : RedirectResolution
        data class Blocked(val blockedUrl: String) : RedirectResolution
        data object TooManyRedirects : RedirectResolution
        data class Error(val message: String) : RedirectResolution
    }

    /**
     * Sigue redirecciones manualmente validando cada host con isAllowedWallpaperUrl antes de conectar.
     */
    internal inline fun followAllowedRedirects(
        startUrl: String,
        maxRedirects: Int = 3,
        step: (String) -> RedirectStep
    ): RedirectResolution {
        var currentUrl = startUrl
        var hops = 0
        while (true) {
            if (!isAllowedWallpaperUrl(currentUrl)) {
                return RedirectResolution.Blocked(currentUrl)
            }
            when (val res = step(currentUrl)) {
                RedirectStep.Ok -> return RedirectResolution.Allowed(currentUrl)
                is RedirectStep.Error -> return RedirectResolution.Error(res.message)
                is RedirectStep.Redirect -> {
                    hops++
                    if (hops > maxRedirects) return RedirectResolution.TooManyRedirects
                    val resolved = runCatching {
                        resolveAllowedWallpaperRedirect(currentUrl, res.location)
                    }.getOrNull() ?: return RedirectResolution.Blocked(res.location)
                    if (!isAllowedWallpaperUrl(resolved)) {
                        return RedirectResolution.Blocked(resolved)
                    }
                    currentUrl = resolved
                }
            }
        }
    }

    /**
     * Busca un fondo ya guardado por su stem (`wh-<hash>`) sin depender de la extensión inferida de la URL.
     */
    fun findSavedByStemInDir(
        directory: File,
        stem: String,
        validator: (File) -> Boolean = ::isValidImageFile
    ): File? = listSavedInDir(directory).firstOrNull { file ->
        file.nameWithoutExtension == stem && validator(file)
    }

    fun hasSavedWallpaperForUrl(context: Context, url: String): Boolean {
        val clean = url.trim()
        if (clean.isEmpty()) return false
        val dir = directory(context)
        val stem = deterministicWallpaperFilename(clean, wallpaperFileExtension(clean)).substringBeforeLast('.')
        return listSavedInDir(dir).any { it.nameWithoutExtension == stem }
    }

    /**
     * Valida que la URL use HTTPS estricto y pertenezca a un host oficial de Wallhaven sin credenciales embebidas.
     */
    fun isAllowedWallpaperUrl(rawUrl: String): Boolean {
        val clean = rawUrl.trim()
        if (clean.isEmpty()) return false
        return try {
            val uri = URI(clean)
            uri.scheme.equals("https", ignoreCase = true) &&
                uri.userInfo == null &&
                uri.host?.lowercase(Locale.ROOT) in ALLOWED_WALLHAVEN_HOSTS
        } catch (_: Exception) {
            false
        }
    }

    private fun directory(context: Context): File =
        File(context.applicationContext.filesDir, "wallpapers").apply { mkdirs() }

    fun listSavedInDir(directory: File): List<File> =
        directory.listFiles()
            ?.filter { file ->
                file.isFile &&
                    file.length() > 0L &&
                    file.extension.lowercase(Locale.ROOT) in ALLOWED_IMAGE_EXTENSIONS
            }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()

    fun listSaved(context: Context): List<File> = listSavedInDir(directory(context))

    suspend fun listSavedDetailed(context: Context): List<SavedWallpaperItem> = withContext(Dispatchers.IO) {
        listSaved(context).map { file ->
            currentCoroutineContext().ensureActive()
            val (width, height) = resolveImageDimensionsCached(file)
            SavedWallpaperItem(
                file = file,
                uriString = Uri.fromFile(file).toString(),
                width = width,
                height = height,
                fileSizeBytes = file.length(),
                lastModifiedMs = file.lastModified()
            )
        }
    }

    fun isWallpaperUriAccessible(context: Context, uriString: String): Boolean {
        if (uriString.isBlank()) return false
        return try {
            val uri = uriString.toUri()
            when (uri.scheme?.lowercase(Locale.ROOT)) {
                "file" -> {
                    val path = uri.path ?: return false
                    val file = File(path)
                    file.isFile && file.canRead() && file.length() > 0L
                }
                "content" -> {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
                }
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    suspend fun saveFromUrl(context: Context, url: String): WallpaperSaveResult = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext WallpaperSaveResult.Error("No hay un fondo activo para guardar")
        if (!isAllowedWallpaperUrl(url)) {
            return@withContext WallpaperSaveResult.Error("URL de fondo no permitida (solo HTTPS de Wallhaven)")
        }
        val dir = directory(context)
        cleanupOrphanTempFilesInDir(dir)
        val initialExt = wallpaperFileExtension(url)
        val stem = deterministicWallpaperFilename(url, initialExt).substringBeforeLast('.')
        val existingByStem = findSavedByStemInDir(dir, stem)

        if (existingByStem != null) {
            existingByStem.setLastModified(System.currentTimeMillis())
            return@withContext WallpaperSaveResult.Success(existingByStem, alreadyExisted = true)
        }

        if (dir.usableSpace < MIN_FREE_SPACE_BYTES) {
            return@withContext WallpaperSaveResult.Error("Espacio insuficiente en el dispositivo")
        }

        var activeResponse: Response? = null
        try {
            val redirectOutcome = followAllowedRedirects(startUrl = url, maxRedirects = 3) { targetUrl ->
                val request = Request.Builder()
                    .url(targetUrl)
                    .header("User-Agent", "ElLauncherDelCarpincho/2.0")
                    .get()
                    .build()
                val response = CarpinchoHttpClient.noRedirectClient.newCall(request).awaitResponse()
                val code = response.code
                when {
                    code in setOf(301, 302, 303, 307, 308) -> {
                        val location = response.header("Location").orEmpty().trim()
                        response.close()
                        if (location.isEmpty()) {
                            RedirectStep.Error("Redirección inválida al descargar el fondo")
                        } else {
                            RedirectStep.Redirect(location)
                        }
                    }
                    code in 200..299 -> {
                        activeResponse = response
                        RedirectStep.Ok
                    }
                    else -> {
                        response.close()
                        RedirectStep.Error("No se pudo descargar el fondo (HTTP $code)")
                    }
                }
            }
            when (redirectOutcome) {
                is RedirectResolution.Allowed -> Unit
                is RedirectResolution.Blocked ->
                    return@withContext WallpaperSaveResult.Error("Redirección a host no permitido al descargar el fondo")
                RedirectResolution.TooManyRedirects ->
                    return@withContext WallpaperSaveResult.Error("Demasiadas redirecciones al descargar el fondo")
                is RedirectResolution.Error ->
                    return@withContext WallpaperSaveResult.Error(redirectOutcome.message)
            }

            val response = activeResponse
                ?: return@withContext WallpaperSaveResult.Error("No se pudo descargar el fondo")
            val body = response.body ?: return@withContext WallpaperSaveResult.Error("No se pudo descargar el fondo")
            val contentLength = body.contentLength()
            if (contentLength > MAX_WALLPAPER_BYTES) {
                return@withContext WallpaperSaveResult.Error("La imagen supera el tamaño máximo permitido (25 MB)")
            }
            val resolvedExt = extensionFromMimeType(response.header("Content-Type")) ?: initialExt
            val targetName = deterministicWallpaperFilename(url, resolvedExt)
            val ctx = currentCoroutineContext()
            body.byteStream().use { input ->
                writeValidatedWallpaper(dir, targetName, input, checkActive = { ctx.ensureActive() })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            WallpaperSaveResult.Error("Error de red al guardar el fondo")
        } catch (_: Exception) {
            WallpaperSaveResult.Error("No se pudo guardar el fondo")
        } finally {
            activeResponse?.close()
        }
    }

    suspend fun importFromUri(context: Context, uri: Uri): WallpaperSaveResult = withContext(Dispatchers.IO) {
        val dir = directory(context)
        if (dir.usableSpace < MIN_FREE_SPACE_BYTES) {
            return@withContext WallpaperSaveResult.Error("Espacio insuficiente en el dispositivo")
        }
        try {
            val resolver = context.contentResolver
            val mimeExt = extensionFromMimeType(resolver.getType(uri))
            val uriExt = wallpaperFileExtension(uri.toString())
            val extension = mimeExt ?: uriExt

            val stream = resolver.openInputStream(uri)
                ?: return@withContext WallpaperSaveResult.Error("No se pudo abrir el archivo seleccionado")
            stream.use { input ->
                importFromStreamInDir(dir, extension, input)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            WallpaperSaveResult.Error("Sin permiso para leer el archivo seleccionado")
        } catch (_: IOException) {
            WallpaperSaveResult.Error("Error al leer la imagen seleccionada")
        } catch (_: Exception) {
            WallpaperSaveResult.Error("El archivo seleccionado no es una imagen válida")
        }
    }

    /**
     * Importa un stream deduplicando por SHA-256 de su contenido (`import-<hash>.<ext>`).
     * Si el archivo ya existe, actualiza su último uso y devuelve alreadyExisted = true.
     */
    fun importFromStreamInDir(
        directory: File,
        extension: String,
        input: InputStream,
        nowMs: () -> Long = { System.currentTimeMillis() },
        imageValidator: (File) -> Boolean = ::isValidImageFile
    ): WallpaperSaveResult {
        cleanupOrphanTempFilesInDir(directory, nowMs = nowMs())
        val digest = MessageDigest.getInstance("SHA-256")
        return when (val tempRes = streamToValidatedTempFile(directory, input, digest, imageValidator)) {
            is TempStreamResult.Error -> WallpaperSaveResult.Error(tempRes.message)
            is TempStreamResult.Ready -> {
                var renamed = false
                try {
                    val hash = digest.digest().take(16).joinToString("") { "%02x".format(it) }
                    val safeExt = extension.lowercase(Locale.ROOT).takeIf { it in ALLOWED_IMAGE_EXTENSIONS } ?: "jpg"
                    val target = File(directory, "$IMPORT_PREFIX$hash.$safeExt")
                    val timestamp = nowMs()
                    if (target.isFile && target.length() > 0L && imageValidator(target)) {
                        target.setLastModified(timestamp)
                        return WallpaperSaveResult.Success(target, alreadyExisted = true)
                    }
                    if (!tempRes.file.renameTo(target)) {
                        return WallpaperSaveResult.Error("No se pudo finalizar la importación del fondo")
                    }
                    renamed = true
                    target.setLastModified(timestamp)
                    WallpaperSaveResult.Success(target, alreadyExisted = false)
                } finally {
                    if (!renamed) tempRes.file.delete()
                }
            }
        }
    }

    fun deleteInDir(directory: File, file: File): Boolean {
        return try {
            val canonicalTarget = file.canonicalFile
            val canonicalDir = directory.canonicalFile
            if (canonicalTarget.parentFile != canonicalDir) return false
            canonicalTarget.delete()
        } catch (_: IOException) {
            false
        }
    }

    fun delete(context: Context, file: File): Boolean = deleteInDir(directory(context), file)

    /**
     * Poda fondos guardados cuando el total de bytes supera maxBytes, borrando primero los de
     * último uso más antiguo (con desempate por nombre) y respetando siempre los protegidos e importados.
     */
    fun pruneOldWallpapersInDir(
        directory: File,
        keepFilenames: Set<String> = emptySet(),
        maxBytes: Long = DEFAULT_MAX_SAVED_WALLPAPERS_BYTES,
        excludeImported: Boolean = true
    ): Int {
        val safeMaxBytes = maxBytes.coerceAtLeast(0L)
        val imageFiles = listSavedInDir(directory)
        var remainingBytes = imageFiles.sumOf { it.length() }
        if (remainingBytes <= safeMaxBytes) return 0

        val candidates = imageFiles.asSequence()
            .filterNot { it.name in keepFilenames }
            .filterNot { excludeImported && it.name.startsWith(IMPORT_PREFIX) }
            .sortedWith(compareBy<File>({ it.lastModified() }, { it.name }))
            .toList()

        var deleted = 0
        for (file in candidates) {
            if (remainingBytes <= safeMaxBytes) break
            val fileBytes = file.length()
            if (file.delete()) {
                remainingBytes -= fileBytes
                deleted++
            }
        }
        return deleted
    }

    fun pruneOldWallpapers(
        context: Context,
        keepUris: Set<String> = emptySet(),
        maxBytes: Long = DEFAULT_MAX_SAVED_WALLPAPERS_BYTES,
        excludeImported: Boolean = true
    ): Int {
        val keepNames = keepUris.asSequence()
            .filter { it.isNotBlank() }
            .mapNotNull { raw ->
                runCatching {
                    val uri = raw.toUri()
                    if (uri.scheme.equals("file", ignoreCase = true)) {
                        uri.path?.let { File(it).name }
                    } else {
                        null
                    }
                }.getOrNull()
            }
            .toSet()
        return pruneOldWallpapersInDir(directory(context), keepNames, maxBytes, excludeImported)
    }

    private sealed interface TempStreamResult {
        data class Ready(val file: File) : TempStreamResult
        data class Error(val message: String) : TempStreamResult
    }

    private fun streamToValidatedTempFile(
        directory: File,
        input: InputStream,
        digest: MessageDigest? = null,
        imageValidator: (File) -> Boolean = ::isValidImageFile,
        checkActive: () -> Unit = {}
    ): TempStreamResult {
        if (!directory.exists() && !directory.mkdirs()) {
            return TempStreamResult.Error("No se pudo preparar la carpeta de fondos")
        }
        val temporary = File.createTempFile(ORPHAN_TMP_PREFIX, ORPHAN_TMP_SUFFIX, directory)
        var keepTemp = false
        return try {
            val buffer = ByteArray(16 * 1024)
            var totalBytes = 0L
            temporary.outputStream().use { output ->
                while (true) {
                    checkActive()
                    val read = input.read(buffer)
                    if (read == -1) break
                    totalBytes += read
                    if (totalBytes > MAX_WALLPAPER_BYTES) {
                        return TempStreamResult.Error("La imagen supera el límite de 25 MB")
                    }
                    digest?.update(buffer, 0, read)
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
            if (totalBytes == 0L || !imageValidator(temporary)) {
                return TempStreamResult.Error("El archivo está dañado o no es una imagen compatible")
            }
            keepTemp = true
            TempStreamResult.Ready(temporary)
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            TempStreamResult.Error("Error al escribir el fondo en almacenamiento")
        } finally {
            if (!keepTemp) temporary.delete()
        }
    }

    private fun writeValidatedWallpaper(
        directory: File,
        name: String,
        input: InputStream,
        checkActive: () -> Unit = {}
    ): WallpaperSaveResult {
        return when (val tempRes = streamToValidatedTempFile(directory, input, checkActive = checkActive)) {
            is TempStreamResult.Error -> WallpaperSaveResult.Error(tempRes.message)
            is TempStreamResult.Ready -> {
                var renamed = false
                try {
                    val target = File(directory, name)
                    if (!tempRes.file.renameTo(target)) {
                        return WallpaperSaveResult.Error("No se pudo finalizar el guardado del fondo")
                    }
                    renamed = true
                    target.setLastModified(System.currentTimeMillis())
                    WallpaperSaveResult.Success(target)
                } finally {
                    if (!renamed) tempRes.file.delete()
                }
            }
        }
    }

    private fun isValidImageFile(file: File): Boolean {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        return options.outWidth > 0 && options.outHeight > 0
    }
}
