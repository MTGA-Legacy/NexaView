package com.mtga.legacy.nexaview.core.update

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.mtga.legacy.nexaview.BuildConfig
import com.mtga.legacy.nexaview.core.net.BiliClient
import com.mtga.legacy.nexaview.core.net.await
import com.mtga.legacy.nexaview.core.net.bodyOrNull
import com.mtga.legacy.nexaview.core.net.evictConnectionPool
import com.mtga.legacy.nexaview.core.net.ipv4OnlyDns
import com.mtga.legacy.nexaview.core.net.statusCode
import com.mtga.legacy.nexaview.core.net.statusMessage
import com.mtga.legacy.nexaview.core.prefs.AppPrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

object ApkUpdater {
    enum class UpdateChannel(
        val prefValue: String,
        val label: String,
    ) {
        FORMAL(AppPrefs.UPDATE_CHANNEL_FORMAL, "正式版"),
        TEST(AppPrefs.UPDATE_CHANNEL_TEST, "测试版"),
        ;

        companion object {
            fun fromPref(value: String?): UpdateChannel =
                if (value == TEST.prefValue) TEST else FORMAL
        }
    }

    private const val RELEASES_API_URL = "https://api.github.com/repos/MTGA-Legacy/NexaView/releases?per_page=20"
    private const val UPDATE_MANIFEST_ASSET = "NexaView-update.json"
    // The commit release contains architecture-specific files. Keep this fallback
    // versioned as well so a caller never downloads a non-existent generic asset.
    val TEST_APK_URL: String get() = apkUrlFor(BuildConfig.VERSION_NAME, UpdateChannel.TEST)
    val TEST_CHANGELOG_URL: String get() = RELEASES_API_URL

    private const val COOLDOWN_MS = 5_000L

    @Volatile
    private var lastStartedAtMs: Long = 0L

    private val okHttpLazy: Lazy<OkHttpClient> =
        lazy {
            OkHttpClient.Builder()
                .dns(ipv4OnlyDns { BiliClient.prefs.ipv4OnlyEnabled })
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .build()
        }

    private val okHttp: OkHttpClient
        get() = okHttpLazy.value

    fun evictConnections() {
        if (okHttpLazy.isInitialized()) okHttp.evictConnectionPool()
    }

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
    }

    data class RemoteUpdate(
        val versionName: String,
        val changelog: String,
        val channel: UpdateChannel = UpdateChannel.FORMAL,
        val apkUrl: String? = null,
        val versionCode: Int? = null,
        val testBuildNumber: Int? = null,
        val commit: String? = null,
        val architecture: String? = null,
        val abi: String? = null,
        val minSdk: Int? = null,
        val versions: List<RemoteUpdate> = emptyList(),
    ) {
        val displayVersionName: String
            get() =
                if (channel == UpdateChannel.TEST && testBuildNumber != null && !commit.isNullOrBlank()) {
                    "$versionName（测试构建 #$testBuildNumber · ${commit.take(7)}）"
                } else if (channel == UpdateChannel.TEST && testBuildNumber != null) {
                    "$versionName（测试构建 #$testBuildNumber）"
                } else if (channel == UpdateChannel.TEST) {
                    "$versionName（测试版）"
                } else {
                    versionName
                }

        val ignoreKey: String
            get() =
                if (channel == UpdateChannel.TEST && versionCode != null) {
                    "${channel.prefValue}:$versionCode"
                } else {
                    "${channel.prefValue}:$versionName"
                }

        val displayChangelog: String
            get() = changelog.ifBlank { "暂无更新日志" }
    }

    fun supportsTestChannel(): Boolean = BuildConfig.FLAVOR == "arm32" || BuildConfig.FLAVOR == "arm64" || BuildConfig.FLAVOR == "all"

    fun currentChannel(): UpdateChannel {
        if (!supportsTestChannel()) return UpdateChannel.FORMAL
        return UpdateChannel.fromPref(BiliClient.prefs.updateChannel)
    }

    fun channelLabel(channel: UpdateChannel = currentChannel()): String = channel.label

    fun markStarted(nowMs: Long = System.currentTimeMillis()) {
        lastStartedAtMs = nowMs
    }

    fun cooldownLeftMs(nowMs: Long = System.currentTimeMillis()): Long {
        val last = lastStartedAtMs
        val left = (last + COOLDOWN_MS) - nowMs
        return left.coerceAtLeast(0)
    }

    suspend fun fetchLatestUpdate(channel: UpdateChannel = currentChannel()): RemoteUpdate {
        return withContext(Dispatchers.IO) {
            var lastError: Throwable? = null
            val maxAttempts = 3
            for (attempt in 1..maxAttempts) {
                ensureActive()
                try {
                    return@withContext when (channel) {
                        UpdateChannel.TEST, UpdateChannel.FORMAL -> fetchReleaseUpdateOnce(channel)
                    }
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    lastError = t
                    val shouldRetry =
                        attempt < maxAttempts &&
                            (t is IOException || t.message?.startsWith("HTTP ") == true)
                    if (!shouldRetry) throw t
                    delay(400L * attempt)
                }
            }
            throw lastError ?: IllegalStateException("fetch latest version failed")
        }
    }

    private fun fetchLatestUpdateOnce(url: String): RemoteUpdate {
        val req =
            Request.Builder()
                .url(url)
                .header("Cache-Control", "no-cache")
                .get()
                .build()
        val call = okHttp.newCall(req)
        val res = call.execute()
        res.use { r ->
            check(r.isSuccessful) { "HTTP ${r.statusCode()} ${r.statusMessage()}" }
            val body = r.bodyOrNull() ?: error("empty body")
            return parseChangelog(body.string())
        }
    }

    private fun fetchTestUpdateOnce(): RemoteUpdate {
        return fetchReleaseUpdateOnce(UpdateChannel.TEST)
    }

    private fun fetchReleaseUpdateOnce(channel: UpdateChannel): RemoteUpdate {
        val request = Request.Builder()
            .url("$RELEASES_API_URL&t=${System.currentTimeMillis()}")
            .header("Accept", "application/vnd.github+json")
            .header("Cache-Control", "no-cache, no-store")
            .get()
            .build()
        okHttp.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.statusCode()} ${response.statusMessage()}" }
            val releases = JSONArray(response.bodyOrNull()?.string() ?: error("empty releases response"))
            val candidates = mutableListOf<RemoteUpdate>()
            for (index in 0 until releases.length()) {
                val release = releases.optJSONObject(index) ?: continue
                if (release.optBoolean("draft", false)) continue
                val assets = release.optJSONArray("assets") ?: continue
                for (assetIndex in 0 until assets.length()) {
                    val asset = assets.optJSONObject(assetIndex) ?: continue
                    if (asset.optString("name") != UPDATE_MANIFEST_ASSET) continue
                    val manifestUrl = asset.optString("browser_download_url").trim()
                    if (manifestUrl.isBlank()) continue
                    val manifestRequest = Request.Builder()
                        .url("$manifestUrl?t=${System.currentTimeMillis()}")
                        .header("Cache-Control", "no-cache, no-store")
                        .get()
                        .build()
                    okHttp.newCall(manifestRequest).execute().use { manifest ->
                        check(manifest.isSuccessful) { "HTTP ${manifest.statusCode()} ${manifest.statusMessage()}" }
                        val raw = manifest.bodyOrNull()?.string() ?: error("empty update manifest")
                        // Test and formal Releases share the repository's Latest
                        // ordering, so select by the signed manifest channel
                        // instead of GitHub's prerelease flag. GitHub's API does
                        // not guarantee release ordering, so collect every valid
                        // manifest and choose the highest version after scanning.
                        runCatching { parseReleaseManifest(raw, channel) }
                            .onSuccess { candidates += it }
                    }
                }
            }
            return selectNewestUpdate(candidates) ?: error("没有找到${channel.label} Release")
        }
    }

    internal fun selectNewestUpdate(candidates: List<RemoteUpdate>): RemoteUpdate? {
        return candidates.maxWithOrNull(
            compareBy<RemoteUpdate> { it.versionCode ?: -1 }
                .thenBy { it.testBuildNumber ?: -1 }
                .thenComparator { left, right ->
                    compareVersion(parseVersion(left.versionName).orEmpty(), parseVersion(right.versionName).orEmpty())
                },
        )
    }

    internal fun parseChangelog(raw: String): RemoteUpdate {
        val versions = parseChangelogVersions(raw)
        return versions.first().copy(versions = versions)
    }

    internal fun parseTestManifest(raw: String): RemoteUpdate = parseReleaseManifest(raw, UpdateChannel.TEST)

    internal fun parseReleaseManifest(raw: String, expectedChannel: UpdateChannel): RemoteUpdate {
        val json = JSONObject(raw)
        check(json.optString("channel") == expectedChannel.prefValue) { "更新清单通道无效" }
        val versionName = json.optString("version_name").trim()
        check(parseVersion(versionName) != null) { "更新版本号无效" }
        val versionCode = json.optLong("version_code", -1L).takeIf { it in 1..Int.MAX_VALUE }?.toInt()
        val buildNumber = json.optLong("build_number", -1L).takeIf { it in 1..Int.MAX_VALUE }?.toInt()
        val commit = json.optString("commit").trim().takeIf { it.isNotBlank() }
        val variant = json.optJSONObject("assets")?.optJSONObject(BuildConfig.FLAVOR)
            ?: error("更新清单缺少当前架构 APK")
        val apkUrl = variant.optString("apk_url").trim().takeIf { it.isNotBlank() }
            ?: error("更新清单缺少 APK 地址")
        val architecture = variant.optString("architecture").trim().takeIf { it.isNotBlank() }
        val abi = variant.optString("abi").trim().takeIf { it.isNotBlank() }
        val minSdk = variant.optLong("min_sdk", -1L).takeIf { it in 1..Int.MAX_VALUE }?.toInt()
        if (architecture != null) check(architecture == BuildConfig.FLAVOR) { "更新架构不匹配" }
        if (minSdk != null) check(minSdk <= Build.VERSION.SDK_INT) { "更新最低系统版本不兼容" }
        return RemoteUpdate(
            versionName = versionName,
            changelog = json.optString("changelog").trim(),
            channel = expectedChannel,
            apkUrl = apkUrl,
            versionCode = versionCode,
            testBuildNumber = buildNumber,
            commit = commit,
            architecture = architecture,
            abi = abi,
            minSdk = minSdk,
        )
    }

    internal fun parseChangelogVersions(raw: String): List<RemoteUpdate> {
        val normalized = raw.replace("\r\n", "\n").replace('\r', '\n').trim()
        check(normalized.isNotBlank()) { "更新日志为空" }

        val lines = normalized.lines()
        val allHeadings =
            lines.withIndex()
                .mapNotNull { (index, line) ->
                    parseVersionHeading(line)?.let { heading -> index to heading }
                }
        check(allHeadings.isNotEmpty()) { "未找到版本标题" }

        val versionLevel = allHeadings.first().second.level
        val headings = allHeadings.filter { (_, heading) -> heading.level == versionLevel }
        return headings.mapIndexed { index, (headingIndex, heading) ->
            val nextHeadingIndex = headings.getOrNull(index + 1)?.first ?: lines.size
            val sectionLines =
                lines.subList(headingIndex + 1, nextHeadingIndex)
                    .dropLastWhile { it.isBlank() }
            val changelog =
                sectionLines
                    .joinToString("\n")
                    .trim()

            RemoteUpdate(
                versionName = heading.versionName,
                changelog = changelog,
            )
        }
    }

    fun apkUrlFor(versionName: String, channel: UpdateChannel = currentChannel()): String {
        val cleanVersion =
            versionName
                .trim()
                .removePrefix("v")
        val suffix = when (architecture) {
            "arm32" -> "arm32-api19"
            "arm64" -> "arm64"
            "all" -> "all"
            else -> architecture
        }
        val releaseTag =
            if (Regex("-commit\\.[0-9]+-[0-9a-f]{7,40}$").containsMatchIn(cleanVersion)) {
                "commit-${cleanVersion.substringAfterLast('-')}"
            } else {
                "v$cleanVersion"
            }
        return "https://github.com/MTGA-Legacy/NexaView/releases/download/$releaseTag/NexaView-$cleanVersion-$suffix.apk"
    }

    private val architecture: String
        get() = BuildConfig.FLAVOR

    fun apkUrlFor(update: RemoteUpdate): String = update.apkUrl ?: apkUrlFor(update.versionName, update.channel)

    private data class VersionHeading(
        val level: Int,
        val versionName: String,
    )

    private fun parseVersionHeading(line: String): VersionHeading? {
        val trimmed = line.trim()
        val match = Regex("""^(#{1,6})\s+\[?v?([0-9]+(?:\.[0-9]+)*(?:[-+][A-Za-z0-9_.-]+)?)\]?(?:\s+.*)?$""").matchEntire(trimmed)
            ?: return null
        val level = match.groupValues[1].length
        val versionName = match.groupValues[2].trim()
        if (parseVersion(versionName) == null) return null
        return VersionHeading(level = level, versionName = versionName)
    }

    fun isRemoteNewer(
        update: RemoteUpdate,
        currentVersionName: String = BuildConfig.VERSION_NAME,
        currentVersionCode: Int = BuildConfig.VERSION_CODE,
    ): Boolean {
        if (update.channel == UpdateChannel.TEST && update.versionCode != null) {
            return update.versionCode > currentVersionCode
        }
        return isRemoteNewer(update.versionName, currentVersionName)
    }

    fun isRemoteNewer(remoteVersionName: String, currentVersionName: String = BuildConfig.VERSION_NAME): Boolean {
        val remote = parseVersion(remoteVersionName) ?: return false
        // Unknown local versions are not comparable and must not trigger an update prompt.
        val current = parseVersion(currentVersionName) ?: return false
        return compareVersion(remote, current) > 0
    }

    suspend fun downloadApkToCache(
        context: Context,
        url: String = TEST_APK_URL,
        onProgress: (Progress) -> Unit,
    ): File {
        onProgress(Progress.Connecting)

        val dir = File(context.cacheDir, "test_update").apply { mkdirs() }
        val part = File(dir, "update.apk.part")
        val target = File(dir, "update.apk")
        runCatching { part.delete() }
        runCatching { target.delete() }

        val downloadUrl = if (supportsTestChannel() && url.contains("github.com/MTGA-Legacy/NexaView/releases")) {
            "$url${if (url.contains('?')) '&' else '?'}t=${System.currentTimeMillis()}"
        } else {
            url
        }
        val req = Request.Builder().url(downloadUrl).get().build()
        val call = okHttp.newCall(req)
        val res = call.await()
        res.use { r ->
            check(r.isSuccessful) { "HTTP ${r.statusCode()} ${r.statusMessage()}" }
            val body = r.bodyOrNull() ?: error("empty body")
            val total = body.contentLength().takeIf { it > 0 }
            withContext(Dispatchers.IO) {
                body.byteStream().use { input ->
                    FileOutputStream(part).use { output ->
                        val buf = ByteArray(32 * 1024)
                        var downloaded = 0L

                        var lastEmitAtMs = 0L
                        var speedAtMs = System.currentTimeMillis()
                        var speedBytes = 0L
                        var bytesPerSecond = 0L

                        while (true) {
                            ensureActive()
                            val read = input.read(buf)
                            if (read <= 0) break
                            output.write(buf, 0, read)
                            downloaded += read

                            // Speed estimate (1s window)
                            speedBytes += read
                            val nowMs = System.currentTimeMillis()
                            val speedElapsedMs = nowMs - speedAtMs
                            if (speedElapsedMs >= 1_000) {
                                bytesPerSecond = (speedBytes * 1_000L / speedElapsedMs.coerceAtLeast(1)).coerceAtLeast(0)
                                speedBytes = 0L
                                speedAtMs = nowMs
                            }

                            // UI progress: at most 5 updates per second.
                            if (nowMs - lastEmitAtMs >= 200) {
                                lastEmitAtMs = nowMs
                                onProgress(Progress.Downloading(downloadedBytes = downloaded, totalBytes = total, bytesPerSecond = bytesPerSecond))
                            }
                        }
                        output.fd.sync()
                    }
                }
            }
        }

        check(part.exists() && part.length() > 0) { "downloaded file is empty" }
        check(part.renameTo(target)) { "rename failed" }
        return target
    }

    fun installApk(context: Context, apkFile: File) {
        val uri = installUriFor(context, apkFile)
        val intent =
            Intent(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        grantInstallerReadPermissions(context, intent, uri)
        context.startActivity(intent)
    }

    @SuppressLint("SetWorldReadable")
    private fun installUriFor(context: Context, apkFile: File): Uri {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val authority = "${context.packageName}.fileprovider"
            FileProvider.getUriForFile(context, authority, apkFile)
        } else {
            apkFile.setReadable(true, false)
            Uri.fromFile(apkFile)
        }
    }

    @Suppress("DEPRECATION")
    private fun grantInstallerReadPermissions(
        context: Context,
        intent: Intent,
        uri: Uri,
    ) {
        if (uri.scheme != "content") return

        val installers =
            context.packageManager.queryIntentActivities(
                intent,
                PackageManager.MATCH_DEFAULT_ONLY,
            )
        for (installer in installers) {
            val packageName = installer.activityInfo?.packageName ?: continue
            context.grantUriPermission(packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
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

    private fun parseVersion(raw: String): List<Int>? {
        val cleaned = raw.trim().removePrefix("v")
        val digitsOnly =
            cleaned.takeWhile { ch ->
                ch.isDigit() || ch == '.'
            }
        if (digitsOnly.isBlank()) return null
        val parts = digitsOnly.split('.').filter { it.isNotBlank() }
        if (parts.isEmpty()) return null
        val nums = parts.map { it.toIntOrNull() ?: return null }
        return nums
    }

    private fun compareVersion(a: List<Int>, b: List<Int>): Int {
        val max = maxOf(a.size, b.size)
        for (i in 0 until max) {
            val ai = a.getOrElse(i) { 0 }
            val bi = b.getOrElse(i) { 0 }
            if (ai != bi) return ai.compareTo(bi)
        }
        return 0
    }
}
