package com.mtga.legacy.nexaview.feature.player.engine

import android.content.Context
import android.os.Build
import com.mtga.legacy.nexaview.core.util.DeviceAbi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.danmaku.ijk.media.player.IjkLibLoader
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.roundToInt

internal object IjkPlayerPlugin {
    private const val SO_FILE_NAME = "libijkplayer.so"
    private const val INSTALL_STAMP_FILE_NAME = "install_stamp"
    private const val REQUIRED_INSTALL_STAMP = 4
    private const val MIN_SO_BYTES = 1_000_000L

    private val supportedAbis: Set<String> =
        linkedSetOf(
            "arm64-v8a",
            "armeabi-v7a",
            "x86_64",
            "x86",
        )

    sealed class Progress {
        data object Connecting : Progress()

        data class Downloading(
            val downloadedBytes: Long,
            val totalBytes: Long?,
            val bytesPerSecond: Long,
        ) : Progress() {
            val percent: Int? =
                totalBytes?.takeIf { it > 0 }?.let { total ->
                    ((downloadedBytes.toDouble() / total.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
                }

            val hint: String =
                buildString {
                    if (totalBytes != null && totalBytes > 0) {
                        append("${formatBytes(downloadedBytes)} / ${formatBytes(totalBytes)}")
                    } else {
                        append(formatBytes(downloadedBytes))
                    }
                    if (bytesPerSecond > 0) append("（${formatBytes(bytesPerSecond)}/s）")
                }
        }

        data class Extracting(
            val extractedBytes: Long,
        ) : Progress() {
            val hint: String = "${formatBytes(extractedBytes)}"
        }
    }

    enum class InstallStatus {
        Unsupported,
        NotInstalled,
        NeedsUpdate,
        Installed,
    }

    fun deviceAbi(): String? {
        return DeviceAbi.getSupportedAbis().firstOrNull { supportedAbis.contains(it) }
    }

    fun status(context: Context, abi: String = deviceAbi().orEmpty()): InstallStatus {
        if (abi.isBlank()) return InstallStatus.Unsupported
        val so = soFile(context, abi)
        if (!so.exists() || !so.isFile) return InstallStatus.NotInstalled
        if (so.length() < MIN_SO_BYTES) return InstallStatus.NotInstalled
        if (!looksLikeElf(so)) return InstallStatus.NotInstalled
        return if (readInstallStamp(context, abi) == REQUIRED_INSTALL_STAMP) {
            InstallStatus.Installed
        } else {
            InstallStatus.NeedsUpdate
        }
    }

    fun isInstalled(context: Context, abi: String = deviceAbi().orEmpty()): Boolean {
        return status(context, abi) == InstallStatus.Installed
    }

    fun soFile(context: Context, abi: String = deviceAbi().orEmpty()): File {
        val safeAbi = abi.trim()
        // Use a separate directory for the API 19 build so it doesn't collide with the
        // standard build if the user ever upgrades to a newer device.
        val variant = if (Build.VERSION.SDK_INT < 21) "$safeAbi-api19" else safeAbi
        val dir = File(context.applicationContext.filesDir, "plugins/ijkplayer/$variant").apply { mkdirs() }
        return File(dir, SO_FILE_NAME)
    }

    fun libLoaderOrNull(context: Context): IjkLibLoader? {
        val abi = deviceAbi() ?: return null
        val so = soFile(context, abi)
        if (!isInstalled(context, abi)) return null
        val soPath = so.absolutePath
        return IjkLibLoader { libName ->
            if (libName == "ijkplayer") {
                System.load(soPath)
            } else {
                System.loadLibrary(libName)
            }
        }
    }

    suspend fun installIfNeeded(
        context: Context,
        onProgress: (Progress) -> Unit,
    ): File {
        val appContext = context.applicationContext
        val abi = deviceAbi() ?: throw IOException("不支持的 ABI：${DeviceAbi.getSupportedAbis().joinToString()}")
        if (isInstalled(appContext, abi)) return soFile(appContext, abi)

        return withContext(Dispatchers.IO) {
            if (isInstalled(appContext, abi)) return@withContext soFile(appContext, abi)

            // The native player is bundled in the signed APK for every supported ABI.
            // Do not fetch executable code from an unrelated historical host at runtime.
            return@withContext tryExtractBundledSo(appContext, abi)
                ?: throw IOException("当前 APK 未包含 $abi 播放器内核")
        }
    }

    private fun tryExtractBundledSo(context: Context, abi: String): File? {
        return try {
            val nativeLibDir = context.applicationInfo.nativeLibraryDir
            val bundledSo = File(nativeLibDir, SO_FILE_NAME)
            if (!bundledSo.exists() || !bundledSo.isFile) return null
            if (bundledSo.length() < MIN_SO_BYTES) return null
            if (!looksLikeElf(bundledSo)) return null

            val targetSo = soFile(context, abi)
            targetSo.parentFile?.mkdirs()
            bundledSo.copyTo(targetSo, overwrite = true)
            validateInstalledSo(targetSo)
            writeInstallStamp(context, abi)

            if (isInstalled(context, abi)) targetSo else null
        } catch (e: Exception) {
            null
        }
    }

    private fun validateInstalledSo(file: File) {
        check(file.exists() && file.isFile) { "so 不存在" }
        check(file.length() >= MIN_SO_BYTES) { "so 文件过小（${file.length()} bytes）" }
        check(looksLikeElf(file)) { "so 文件格式不正确" }
    }

    private fun installStampFile(context: Context, abi: String): File {
        return File(soFile(context, abi).parentFile, INSTALL_STAMP_FILE_NAME)
    }

    private fun readInstallStamp(context: Context, abi: String): Int? {
        return runCatching {
            installStampFile(context, abi)
                .takeIf { it.exists() && it.isFile }
                ?.readText(Charsets.UTF_8)
                ?.trim()
                ?.toIntOrNull()
        }.getOrNull()
    }

    private fun writeInstallStamp(context: Context, abi: String) {
        val file = installStampFile(context, abi)
        file.parentFile?.mkdirs()
        file.writeText(REQUIRED_INSTALL_STAMP.toString(), Charsets.UTF_8)
    }

    private fun looksLikeElf(file: File): Boolean {
        return runCatching {
            FileInputStream(file).use { input ->
                val head = ByteArray(4)
                val n = input.read(head)
                n == 4 && head[0] == 0x7F.toByte() && head[1] == 'E'.code.toByte() && head[2] == 'L'.code.toByte() && head[3] == 'F'.code.toByte()
            }
        }.getOrDefault(false)
    }

    private fun formatBytes(bytes: Long): String {
        val b = bytes.coerceAtLeast(0)
        if (b < 1024) return "${b}B"
        val kb = b / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.1fKB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.1fMB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2fGB", gb)
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    }
}
