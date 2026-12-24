/**
 * Qué hace: Caché persistente en disco para íconos renderizados (WebP sin pérdida) con escritura atómica e invalidación por paquete/versión.
 * Cómo se usa: Instanciar FileIconDiskCache(context.cacheDir) y pasarlo a IconPipelineEngine desde AdaptiveIconCache.
 */
package ar.carpincho.launcher.data.apps

import ar.carpincho.launcher.domain.model.IconShape
import java.io.File
import java.security.MessageDigest

const val ICON_RENDER_PIPELINE_VERSION = 2

data class IconDiskKey(
    val componentKey: String,
    val userSerial: Long,
    val lastUpdateTime: Long,
    val sizeBucketPx: Int,
    val shape: IconShape,
    val useThemedIcons: Boolean,
    val themedBgColor: Int,
    val themedFgColor: Int,
    val legacyBgColor: Int,
    val densityDpi: Int,
    val pipelineVersion: Int = ICON_RENDER_PIPELINE_VERSION
) {
    val packageName: String
        get() = componentKey.substringBefore('/')

    fun stableHashHex(): String {
        val raw = buildString {
            append(componentKey)
            append('|').append(userSerial)
            append('|').append(lastUpdateTime)
            append('|').append(sizeBucketPx)
            append('|').append(shape.name)
            append('|').append(useThemedIcons)
            append('|').append(if (useThemedIcons) themedBgColor else 0)
            append('|').append(if (useThemedIcons) themedFgColor else 0)
            append('|').append(legacyBgColor)
            append('|').append(densityDpi)
            append('|').append(pipelineVersion)
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return buildString(16) {
            for (i in 0 until 8) {
                val b = digest[i].toInt() and 0xFF
                append(HEX_CHARS[b ushr 4])
                append(HEX_CHARS[b and 0x0F])
            }
        }
    }

    private companion object {
        const val HEX_CHARS = "0123456789abcdef"
    }
}

interface IconDiskStore {
    fun get(key: IconDiskKey): ByteArray?
    fun put(key: IconDiskKey, bytes: ByteArray)
    fun invalidatePackage(packageName: String)
    fun invalidatePackages(packageNames: Collection<String>)
    fun clear()
}

class FileIconDiskCache(
    cacheDir: File,
    private val maxSizeBytes: Long = DEFAULT_MAX_SIZE_BYTES
) : IconDiskStore {

    private val iconsDir = File(cacheDir, "icons")
    private val ioLock = Any()
    private var sizeInitialized = false
    private var currentSizeBytes = 0L

    internal var evictionScanCount: Int = 0
        private set

    override fun get(key: IconDiskKey): ByteArray? = synchronized(ioLock) {
        val file = fileFor(key)
        if (!file.isFile) return null
        return runCatching {
            val bytes = file.readBytes()
            if (bytes.isEmpty()) return null
            file.setLastModified(System.currentTimeMillis())
            bytes
        }.getOrNull()
    }

    override fun put(key: IconDiskKey, bytes: ByteArray) {
        if (bytes.isEmpty() || maxSizeBytes <= 0L) return
        synchronized(ioLock) {
            if (!iconsDir.exists() && !iconsDir.mkdirs() && !iconsDir.isDirectory) return
            ensureSizeInitializedLocked()
            val target = fileFor(key)
            val previousSize = if (target.isFile) target.length() else 0L
            val tmp = File(iconsDir, "${target.name}.${System.nanoTime()}.tmp")
            val written = runCatching {
                tmp.writeBytes(bytes)
                if (target.exists()) target.delete()
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                target.setLastModified(System.currentTimeMillis())
                true
            }.getOrDefault(false)
            if (!written) {
                try {
                    tmp.delete()
                } catch (_: Throwable) {}
                return
            }
            currentSizeBytes = (currentSizeBytes - previousSize + bytes.size.toLong()).coerceAtLeast(0L)
            if (currentSizeBytes > maxSizeBytes) {
                evictIfNeededLocked()
            }
        }
    }

    override fun invalidatePackage(packageName: String) {
        if (packageName.isBlank()) return
        invalidatePackages(listOf(packageName))
    }

    override fun invalidatePackages(packageNames: Collection<String>) {
        val prefixes = packageNames
            .asSequence()
            .filter { it.isNotBlank() }
            .map { "${sanitizePackage(it)}__" }
            .toList()
        if (prefixes.isEmpty()) return
        synchronized(ioLock) {
            val files = iconsDir.listFiles() ?: return
            var removedBytes = 0L
            for (file in files) {
                if (prefixes.any { file.name.startsWith(it) }) {
                    val len = if (file.isFile) file.length() else 0L
                    try {
                        if (file.delete()) removedBytes += len
                    } catch (_: Throwable) {}
                }
            }
            if (sizeInitialized) {
                currentSizeBytes = (currentSizeBytes - removedBytes).coerceAtLeast(0L)
            }
        }
    }

    override fun clear() {
        synchronized(ioLock) {
            val files = iconsDir.listFiles() ?: return
            for (file in files) {
                try {
                    file.delete()
                } catch (_: Throwable) {}
            }
            currentSizeBytes = 0L
            sizeInitialized = true
        }
    }

    private fun fileFor(key: IconDiskKey): File {
        val pkgPrefix = sanitizePackage(key.packageName)
        return File(iconsDir, "${pkgPrefix}__${key.stableHashHex()}.webp")
    }

    private fun sanitizePackage(pkg: String): String =
        pkg.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "app" }

    private fun ensureSizeInitializedLocked() {
        if (sizeInitialized) return
        val files = iconsDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") }.orEmpty()
        currentSizeBytes = files.sumOf { it.length() }
        sizeInitialized = true
    }

    private fun evictIfNeededLocked() {
        evictionScanCount++
        val files = iconsDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: return
        var totalBytes = files.sumOf { it.length() }
        if (totalBytes <= maxSizeBytes) {
            currentSizeBytes = totalBytes
            return
        }
        val ordered = files.sortedBy { it.lastModified() }
        for (file in ordered) {
            if (totalBytes <= maxSizeBytes) break
            val len = file.length()
            if (runCatching { file.delete() }.getOrDefault(false)) {
                totalBytes -= len
            }
        }
        currentSizeBytes = totalBytes.coerceAtLeast(0L)
    }

    companion object {
        const val DEFAULT_MAX_SIZE_BYTES = 32L * 1024L * 1024L
    }
}
