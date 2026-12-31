package io.github.lovislog.lexi

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

private const val PUBLISHED_PACKAGE = "io.github.lovislog.lexi.refactorcheck"
private const val RELEASES_API = "https://api.github.com/repos/Lovis-Log/Lexi/releases?per_page=100"
private const val RELEASES_DOWNLOAD = "https://github.com/Lovis-Log/Lexi/releases/download"
private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

internal data class AppUpdate(
    val tag: String,
    val notes: String,
    val apkName: String,
    val size: Long,
    val sha256: String,
) {
    val versionName get() = tag.removePrefix("v")
}

internal sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data object Checking : AppUpdateState
    data object UpToDate : AppUpdateState
    data object CheckFailed : AppUpdateState
    data class Available(val release: AppUpdate, val downloadFailed: Boolean = false) : AppUpdateState
    data class Downloading(val percent: Int) : AppUpdateState
    data class Ready(
        val release: AppUpdate,
        val apk: File,
        val installIssue: UpdateInstallIssue? = null,
    ) : AppUpdateState
}

internal enum class UpdateInstallIssue { AllowSource, InstallerUnavailable }

internal class AppUpdates(private val app: Context, private val scope: CoroutineScope) {
    val availableForThisBuild = app.packageName == PUBLISHED_PACKAGE
    private val installed by lazy { app.packageManager.getPackageInfo(app.packageName, signingFlags()) }
    val currentVersion: String get() = installed.versionName.orEmpty()

    private val client by lazy {
        OkHttpClient.Builder()
            .followSslRedirects(false)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }
    private val status = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state = status.asStateFlow()
    private var downloadJob: Job? = null
    private var pendingOffer: AppUpdateState.Available? = null

    fun check() {
        when (status.value) {
            AppUpdateState.Idle, AppUpdateState.UpToDate, AppUpdateState.CheckFailed -> Unit
            else -> return
        }
        status.value = AppUpdateState.Checking
        scope.launch {
            status.value = try {
                val update = runInterruptible(Dispatchers.IO) {
                    val request = Request.Builder().url(RELEASES_API)
                        .header("Accept", "application/vnd.github+json")
                        .build()
                    val call = client.newCall(request)
                    call.timeout().timeout(20, TimeUnit.SECONDS)
                    call.execute().use { response ->
                        val source = response.body?.source()
                        if (!response.isSuccessful || source == null) throw IOException("Cannot read releases")
                        if (source.request(2 * 1024 * 1024L + 1)) throw IOException("Releases payload too large")
                        latestAppUpdate(source.readUtf8(), currentVersion)
                    }
                }
                if (update == null) AppUpdateState.UpToDate else AppUpdateState.Available(update)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                AppUpdateState.CheckFailed
            }
        }
    }

    fun dismiss() {
        when (status.value) {
            is AppUpdateState.Available, is AppUpdateState.Ready -> status.value = AppUpdateState.Idle
            else -> Unit
        }
    }

    fun download() {
        val offer = status.value as? AppUpdateState.Available ?: return
        pendingOffer = offer.copy(downloadFailed = false)
        status.value = AppUpdateState.Downloading(0)
        downloadJob?.cancel()
        var currentJob: Job? = null
        currentJob = scope.launch {
            status.value = try {
                val apk = runInterruptible(Dispatchers.IO) { downloadApk(offer.release) }
                AppUpdateState.Ready(offer.release, apk)
            } catch (cancelled: CancellationException) {
                if (downloadJob === currentJob && status.value is AppUpdateState.Downloading) {
                    status.value = pendingOffer ?: AppUpdateState.Idle
                }
                throw cancelled
            } catch (failure: Exception) {
                Log.w("AppUpdates", "Could not download or verify the APK", failure)
                offer.copy(downloadFailed = true)
            }
        }
        downloadJob = currentJob
    }

    fun cancelDownload() {
        if (status.value !is AppUpdateState.Downloading) return
        downloadJob?.cancel()
        downloadJob = null
        status.value = pendingOffer ?: AppUpdateState.Idle
    }

    fun install(context: Context) {
        val ready = status.value as? AppUpdateState.Ready ?: return
        if (!ready.apk.isFile) {
            status.value = AppUpdateState.Available(ready.release, downloadFailed = true)
            return
        }
        try {
            if (!app.packageManager.canRequestPackageInstalls()) {
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}")))
                status.value = ready.copy(installIssue = UpdateInstallIssue.AllowSource)
                return
            }
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.photo", ready.apk)
            context.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, APK_MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
            status.value = ready.copy(installIssue = null)
        } catch (_: ActivityNotFoundException) {
            status.value = ready.copy(installIssue = UpdateInstallIssue.InstallerUnavailable)
        } catch (_: SecurityException) {
            status.value = ready.copy(installIssue = UpdateInstallIssue.InstallerUnavailable)
        }
    }

    private fun downloadApk(update: AppUpdate): File {
        val directory = File(app.cacheDir, "app-updates").apply { mkdirs() }
        val apk = File(directory, "${update.sha256}.apk")
        if (apk.length() == update.size && apk.inputStream().use { it.sha256() } == update.sha256) {
            verifyPackage(apk, update)
            return apk
        }

        val temp = File.createTempFile("lexi-part-", ".apk", directory)
        try {
            val request = Request.Builder()
                .url("$RELEASES_DOWNLOAD/${update.tag}/${update.apkName}")
                .build()
            val call = client.newCall(request)
            call.timeout().timeout(10, TimeUnit.MINUTES)
            call.execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null) throw IOException("Cannot download update")
                body.byteStream().use { input ->
                    temp.outputStream().buffered().use { output ->
                        val digest = MessageDigest.getInstance("SHA-256")
                        val buffer = ByteArray(64 * 1024)
                        var received = 0L
                        var percent = 0
                        while (true) {
                            val count = input.read(buffer)
                            if (count == -1) break
                            received += count
                            if (received > update.size) throw IOException("Unexpected update size")
                            digest.update(buffer, 0, count)
                            output.write(buffer, 0, count)
                            val nextPercent = ((received.toDouble() / update.size) * 100).toInt().coerceAtMost(99)
                            if (nextPercent != percent) {
                                percent = nextPercent
                                status.value = AppUpdateState.Downloading(percent)
                            }
                        }
                        if (received != update.size || digest.digest().hex() != update.sha256) {
                            throw IOException("Update checksum mismatch")
                        }
                    }
                }
            }
            verifyPackage(temp, update)
            if (!temp.renameTo(apk)) throw IOException("Cannot save update")
            return apk
        } finally {
            temp.delete()
        }
    }

    private fun verifyPackage(apk: File, update: AppUpdate) {
        val incoming = app.packageManager.getPackageArchiveInfo(apk.path, signingFlags())
            ?: throw IOException("Invalid update APK")
        val incomingSignatures = incoming.currentSignatures()
        if (incoming.packageName != app.packageName || incoming.versionName != update.versionName ||
            PackageInfoCompat.getLongVersionCode(incoming) <= PackageInfoCompat.getLongVersionCode(installed) ||
            incomingSignatures.isEmpty() || incomingSignatures != installed.currentSignatures()
        ) {
            throw IOException("APK is incompatible with this installation")
        }
    }
}

private fun java.io.InputStream.sha256(): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val count = read(buffer)
        if (count == -1) return digest.digest().hex()
        digest.update(buffer, 0, count)
    }
}

private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

@Suppress("DEPRECATION")
private fun signingFlags() = if (Build.VERSION.SDK_INT >= 28) {
    PackageManager.GET_SIGNING_CERTIFICATES
} else {
    PackageManager.GET_SIGNATURES
}

@Suppress("DEPRECATION")
private fun PackageInfo.currentSignatures() = if (Build.VERSION.SDK_INT >= 28) {
    signingInfo?.apkContentsSigners.orEmpty().toSet()
} else {
    signatures.orEmpty().toSet()
}

@Serializable
private data class GitHubRelease(
    @SerialName("tag_name") val tag: String,
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val body: String? = null,
    val assets: List<GitHubAsset> = emptyList(),
)

@Serializable
private data class GitHubAsset(
    val name: String,
    val state: String,
    val size: Long,
    val digest: String? = null,
)

private data class ReleaseVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<ReleaseVersion> {
    override fun compareTo(other: ReleaseVersion) = compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })
}

private val versionPattern = Regex("""(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)""")
private val digestPattern = Regex("sha256:[0-9a-f]{64}")
private val releaseJson = Json { ignoreUnknownKeys = true }

private fun releaseVersion(value: String): ReleaseVersion? {
    val match = versionPattern.matchEntire(value) ?: return null
    val (major, minor, patch) = match.destructured
    return ReleaseVersion(major.toIntOrNull() ?: return null, minor.toIntOrNull() ?: return null, patch.toIntOrNull() ?: return null)
}

internal fun latestAppUpdate(json: String, installedVersion: String): AppUpdate? {
    val installed = requireNotNull(releaseVersion(installedVersion.removeSuffix("-preview")))
    return releaseJson.decodeFromString<List<GitHubRelease>>(json)
        .asSequence()
        .filterNot { it.draft || it.prerelease }
        .mapNotNull { release ->
            if (!release.tag.startsWith("v")) return@mapNotNull null
            val version = releaseVersion(release.tag.removePrefix("v")) ?: return@mapNotNull null
            if (version <= installed) return@mapNotNull null
            val asset = release.assets.firstOrNull { it.name == "Lexi-${release.tag}.apk" && it.state == "uploaded" && it.size > 0 }
                ?: return@mapNotNull null
            val digest = asset.digest?.takeIf(digestPattern::matches) ?: return@mapNotNull null
            version to AppUpdate(release.tag, release.body.orEmpty(), asset.name, asset.size, digest.removePrefix("sha256:"))
        }
        .maxByOrNull { it.first }
        ?.second
}
