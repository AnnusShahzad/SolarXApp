package io.github.annusshahzad.solarx.update

import android.content.Context
import android.os.Build
import io.github.annusshahzad.solarx.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

sealed interface AppUpdateState {
    data object Idle : AppUpdateState
    data class Ready(val versionName: String, val apk: File) : AppUpdateState
}

/**
 * Checks GitHub on startup, downloads the matching ABI APK, and stays silent when offline.
 */
class AppUpdater(
    context: Context,
    private val client: GithubUpdateClient = GithubUpdateClient(),
) {
    private val appContext = context.applicationContext
    private val _state = MutableStateFlow<AppUpdateState>(AppUpdateState.Idle)
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    suspend fun checkAndDownload() {
        val ready = withContext(Dispatchers.IO) { findAndDownload() } ?: return
        _state.value = ready
    }

    fun installReadyUpdate() {
        val ready = _state.value as? AppUpdateState.Ready ?: return
        AppUpdateInstaller.install(appContext, ready.apk)
    }

    fun dismiss() {
        _state.value = AppUpdateState.Idle
    }

    private fun findAndDownload(): AppUpdateState.Ready? {
        val release = client.fetchLatest() ?: return null
        if (!AppVersion.isRemoteNewer(release.versionName, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)) {
            return null
        }
        val apkAsset = AbiApkSelector.pick(
            assets = release.assets,
            supportedAbis = Build.SUPPORTED_ABIS.toList(),
            versionName = release.versionName,
        ) ?: return null

        val expected = expectedChecksum(release, apkAsset) ?: return null
        val dir = File(appContext.cacheDir, "updates").apply { mkdirs() }
        val apk = File(dir, apkAsset.name)
        if (apk.isFile && Checksums.matches(apk.readBytes(), expected)) {
            return AppUpdateState.Ready(release.versionName, apk)
        }
        if (!client.downloadVerified(apkAsset, apk, expected)) return null
        return AppUpdateState.Ready(release.versionName, apk)
    }

    private fun expectedChecksum(release: GithubRelease, asset: GithubAsset): String? {
        Checksums.normalize(asset.digest)?.let { return it }
        val sums = client.fetchChecksums(release) ?: return null
        return Checksums.parseSha256Sums(sums, asset.name)
    }
}
