package com.ysp.player.core.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.ysp.player.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

enum class AppUpdateStatus {
    IDLE,
    CHECKING,
    AVAILABLE,
    UP_TO_DATE,
    DOWNLOADING,
    READY_TO_INSTALL,
    ERROR
}

enum class InstallLaunchResult {
    LAUNCHED,
    NEEDS_PERMISSION,
    MISSING_FILE,
    FAILED
}

data class AndroidUpdateInfo(
    val currentVersion: String,
    val latestVersion: String,
    val tagName: String,
    val releaseName: String,
    val notes: String,
    val downloadUrl: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val sha256Digest: String? = null,
    val releasePageUrl: String
)

data class AppUpdateUiState(
    val status: AppUpdateStatus = AppUpdateStatus.IDLE,
    val currentVersion: String = AppUpdateMatcher.formatSemver(BuildConfig.VERSION_NAME),
    val info: AndroidUpdateInfo? = null,
    val progress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val apkFilePath: String? = null,
    val message: String? = null
)

@Serializable
private data class GitHubReleaseDto(
    @SerialName("tag_name") val tagName: String = "",
    val name: String? = null,
    val body: String? = null,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    @SerialName("html_url") val htmlUrl: String? = null,
    val assets: List<GitHubAssetDto> = emptyList()
)

@Serializable
private data class GitHubAssetDto(
    val name: String = "",
    val size: Long = 0L,
    @SerialName("browser_download_url") val browserDownloadUrl: String = "",
    val digest: String? = null
)

object AppUpdateMatcher {
    const val ANDROID_TAG_PREFIX = "ysp-android-v"

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun normalizeSemver(raw: String): Triple<Int, Int, Int>? {
        val cleaned = raw
            .trim()
            .replace(Regex("^ysp-(?:android|desktop)-v", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^v", RegexOption.IGNORE_CASE), "")
            .substringBefore('-')
            .substringBefore('+')
        val match = Regex("^(\\d+)(?:\\.(\\d+))?(?:\\.(\\d+))?$").matchEntire(cleaned) ?: return null
        val major = match.groupValues[1].toIntOrNull() ?: return null
        val minor = match.groupValues[2].toIntOrNull() ?: 0
        val patch = match.groupValues[3].toIntOrNull() ?: 0
        return Triple(major, minor, patch)
    }

    fun compareSemver(a: String, b: String): Int {
        val pa = normalizeSemver(a) ?: return 0
        val pb = normalizeSemver(b) ?: return 0
        if (pa.first != pb.first) return pa.first.compareTo(pb.first)
        if (pa.second != pb.second) return pa.second.compareTo(pb.second)
        return pa.third.compareTo(pb.third)
    }

    fun verifySha256Hex(actualHex: String, expectedDigest: String?): Boolean {
        if (expectedDigest.isNullOrBlank()) return true
        val cleaned = expectedDigest.trim().lowercase()
        val expectedHex = if (cleaned.startsWith("sha256:")) cleaned.removePrefix("sha256:") else cleaned
        if (!Regex("^[a-f0-9]{64}$").matches(expectedHex)) return false
        return actualHex.trim().lowercase() == expectedHex
    }

    fun formatSemver(raw: String): String {
        val p = normalizeSemver(raw) ?: return raw
        return "${p.first}.${p.second}.${p.third}"
    }

    fun selectAndroidRelease(jsonPayload: String, currentVersion: String): AndroidUpdateInfo? {
        val releases = runCatching {
            json.decodeFromString<List<GitHubReleaseDto>>(jsonPayload)
        }.getOrNull() ?: return null

        var bestRelease: GitHubReleaseDto? = null
        var bestVersion: String? = null
        var bestAsset: GitHubAssetDto? = null

        for (release in releases) {
            if (release.draft || release.prerelease) continue
            if (!release.tagName.startsWith(ANDROID_TAG_PREFIX, ignoreCase = true)) continue

            val version = formatSemver(release.tagName)
            if (normalizeSemver(version) == null) continue

            val apkAsset = release.assets.firstOrNull {
                it.name.endsWith(".apk", ignoreCase = true) && it.browserDownloadUrl.isNotBlank()
            } ?: continue

            if (bestVersion == null || compareSemver(version, bestVersion) > 0) {
                bestRelease = release
                bestVersion = version
                bestAsset = apkAsset
            }
        }

        val chosenRelease = bestRelease ?: return null
        val chosenVersion = bestVersion ?: return null
        val chosenAsset = bestAsset ?: return null

        if (compareSemver(chosenVersion, currentVersion) <= 0) return null

        return AndroidUpdateInfo(
            currentVersion = formatSemver(currentVersion),
            latestVersion = chosenVersion,
            tagName = chosenRelease.tagName,
            releaseName = chosenRelease.name?.takeIf { it.isNotBlank() } ?: "YSP Android v$chosenVersion",
            notes = chosenRelease.body?.trim().orEmpty(),
            downloadUrl = chosenAsset.browserDownloadUrl,
            fileName = chosenAsset.name,
            fileSizeBytes = chosenAsset.size,
            sha256Digest = chosenAsset.digest?.trim()?.takeIf { it.isNotBlank() },
            releasePageUrl = chosenRelease.htmlUrl
                ?: "https://github.com/jonasmikea/Projetos_DEV_JM/releases/tag/${chosenRelease.tagName}"
        )
    }
}

@Singleton
class AppUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    companion object {
        private const val RELEASES_API_URL =
            "https://api.github.com/repos/jonasmikea/Projetos_DEV_JM/releases?per_page=25"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(AppUpdateUiState())
    val state: StateFlow<AppUpdateUiState> = _state.asStateFlow()

    private var downloadJob: Job? = null
    private var startupChecked = false

    fun checkOnStartupOnce() {
        if (startupChecked) return
        startupChecked = true
        scope.launch {
            checkForUpdates(silent = true)
        }
    }

    suspend fun checkForUpdates(silent: Boolean = false) {
        val current = _state.value
        if (current.status == AppUpdateStatus.CHECKING || current.status == AppUpdateStatus.DOWNLOADING) {
            return
        }

        if (!silent) {
            _state.update {
                it.copy(
                    status = AppUpdateStatus.CHECKING,
                    message = "Verificando novas versões no GitHub..."
                )
            }
        }

        withContext(Dispatchers.IO) {
            try {
                val conn = (URL(RELEASES_API_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12_000
                    readTimeout = 12_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "YSP-Android/${BuildConfig.VERSION_NAME}")
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    conn.disconnect()
                    throw IllegalStateException("GitHub HTTP $code")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val info = AppUpdateMatcher.selectAndroidRelease(body, BuildConfig.VERSION_NAME)
                if (info == null) {
                    _state.update {
                        it.copy(
                            status = AppUpdateStatus.UP_TO_DATE,
                            info = null,
                            progress = 0f,
                            downloadedBytes = 0L,
                            totalBytes = 0L,
                            apkFilePath = null,
                            message = "Você já está na versão mais recente (v${it.currentVersion})."
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            status = AppUpdateStatus.AVAILABLE,
                            info = info,
                            progress = 0f,
                            downloadedBytes = 0L,
                            totalBytes = info.fileSizeBytes,
                            apkFilePath = null,
                            message = "Nova versão v${info.latestVersion} disponível!"
                        )
                    }
                }
            } catch (e: Exception) {
                if (!silent) {
                    _state.update {
                        it.copy(
                            status = AppUpdateStatus.ERROR,
                            message = "Não foi possível verificar atualizações (${e.message ?: "sem conexão"})."
                        )
                    }
                }
            }
        }
    }

    fun startDownload() {
        val info = _state.value.info ?: return
        if (_state.value.status == AppUpdateStatus.DOWNLOADING) return

        downloadJob?.cancel()
        downloadJob = scope.launch {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val safeName = "ysp-update-${info.latestVersion}.apk"
            val targetFile = File(updatesDir, safeName)
            val partFile = File(updatesDir, "$safeName.part")

            _state.update {
                it.copy(
                    status = AppUpdateStatus.DOWNLOADING,
                    progress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = info.fileSizeBytes,
                    apkFilePath = null,
                    message = "Baixando YSP v${info.latestVersion}..."
                )
            }

            try {
                val conn = openFollowingRedirects(info.downloadUrl)
                val code = conn.responseCode
                if (code !in 200..299) {
                    conn.disconnect()
                    throw IllegalStateException("HTTP $code ao baixar APK")
                }

                val contentLength = conn.contentLengthLong
                val totalBytes = if (contentLength > 0L) contentLength else info.fileSizeBytes
                var downloaded = 0L
                var lastEmit = 0L

                val sha256 = MessageDigest.getInstance("SHA-256")
                conn.inputStream.use { input ->
                    FileOutputStream(partFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (isActive) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            sha256.update(buffer, 0, read)
                            output.write(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (now - lastEmit >= 120L) {
                                lastEmit = now
                                val prog = if (totalBytes > 0L) {
                                    (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f)
                                } else 0f
                                _state.update {
                                    it.copy(
                                        status = AppUpdateStatus.DOWNLOADING,
                                        progress = prog,
                                        downloadedBytes = downloaded,
                                        totalBytes = totalBytes
                                    )
                                }
                            }
                        }
                    }
                }
                conn.disconnect()

                if (!isActive) throw CancellationException()

                val actualHex = sha256.digest().joinToString("") { "%02x".format(it) }
                if (!AppUpdateMatcher.verifySha256Hex(actualHex, info.sha256Digest)) {
                    partFile.delete()
                    throw IllegalStateException(
                        "Verificação de integridade SHA-256 falhou. O APK foi descartado por segurança."
                    )
                }

                if (targetFile.exists()) targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }

                _state.update {
                    it.copy(
                        status = AppUpdateStatus.READY_TO_INSTALL,
                        progress = 1f,
                        downloadedBytes = downloaded,
                        totalBytes = if (totalBytes > 0L) totalBytes else downloaded,
                        apkFilePath = targetFile.absolutePath,
                        message = "v${info.latestVersion} baixada! Toque em Instalar APK."
                    )
                }
            } catch (_: CancellationException) {
                partFile.delete()
                _state.update {
                    it.copy(
                        status = AppUpdateStatus.AVAILABLE,
                        progress = 0f,
                        downloadedBytes = 0L,
                        message = "Download cancelado."
                    )
                }
            } catch (e: Exception) {
                partFile.delete()
                _state.update {
                    it.copy(
                        status = AppUpdateStatus.ERROR,
                        progress = 0f,
                        message = "Falha ao baixar APK: ${e.message ?: "erro de rede"}"
                    )
                }
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
    }

    fun installDownloadedApk(activityContext: Context): InstallLaunchResult {
        val apkPath = _state.value.apkFilePath ?: return InstallLaunchResult.MISSING_FILE
        val apkFile = File(apkPath)
        if (!apkFile.exists()) return InstallLaunchResult.MISSING_FILE

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            return runCatching {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                activityContext.startActivity(permIntent)
                InstallLaunchResult.NEEDS_PERMISSION
            }.getOrElse { InstallLaunchResult.FAILED }
        }

        return runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            activityContext.startActivity(installIntent)
            InstallLaunchResult.LAUNCHED
        }.getOrElse { InstallLaunchResult.FAILED }
    }

    private fun openFollowingRedirects(startUrl: String, maxRedirects: Int = 5): HttpURLConnection {
        var currentUrl = startUrl
        repeat(maxRedirects) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                setRequestProperty("User-Agent", "YSP-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) return conn
                currentUrl = URL(URL(currentUrl), location).toString()
            } else {
                return conn
            }
        }
        throw IllegalStateException("Redirecionamentos demais ao baixar APK")
    }
}
