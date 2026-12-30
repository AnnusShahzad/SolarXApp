package io.github.annusshahzad.solarx.update

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/**
 * Checks GitHub Releases and downloads the ABI-matched APK.
 * Network, timeout, and parse failures return null so the app can skip silently.
 */
class GithubUpdateClient(
    private val http: OkHttpClient = downloadHttpClient(),
    private val checkHttp: OkHttpClient = checkHttpClient(),
    private val latestUrl: String = LATEST_RELEASE_URL,
) {
    fun fetchLatest(): GithubRelease? = try {
        val body = get(latestUrl, checkHttp) ?: return null
        GithubReleaseParser.parse(body)
    } catch (_: Exception) {
        null
    }

    fun downloadVerified(
        asset: GithubAsset,
        destination: File,
        expectedSha256: String,
    ): Boolean {
        destination.parentFile?.mkdirs()
        repeat(MAX_ATTEMPTS) { attempt ->
            try {
                if (downloadOnce(asset, destination) && destination.isFile) {
                    val bytes = destination.readBytes()
                    if (Checksums.matches(bytes, expectedSha256)) return true
                    destination.delete()
                }
            } catch (_: Exception) {
                // Retry unless this was the last attempt.
            }
            if (attempt < MAX_ATTEMPTS - 1) {
                Thread.sleep(RETRY_BACKOFF_MS * (attempt + 1))
            }
        }
        return false
    }

    fun fetchChecksums(release: GithubRelease): String? {
        val asset = release.assets.firstOrNull { it.name.equals("SHA256SUMS.txt", ignoreCase = true) }
            ?: return null
        return try {
            get(asset.downloadUrl, http)
        } catch (_: Exception) {
            null
        }
    }

    private fun downloadOnce(asset: GithubAsset, destination: File): Boolean {
        val existing = if (destination.isFile) destination.length() else 0L
        val request = Request.Builder()
            .url(asset.downloadUrl)
            .header("Accept", "application/octet-stream")
            .header("User-Agent", USER_AGENT)
            .apply {
                if (existing > 0L) header("Range", "bytes=$existing-")
            }
            .build()

        http.newCall(request).execute().use { response ->
            if (response.code == 416) {
                destination.delete()
                return false
            }
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body
            val append = response.code == 206 && existing > 0L
            if (!append && destination.exists()) destination.delete()
            RandomAccessFile(destination, "rw").use { out ->
                if (append) out.seek(existing) else out.setLength(0)
                body.byteStream().use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                    }
                }
            }
        }
        return destination.isFile && destination.length() > 0L
    }

    private fun get(url: String, client: OkHttpClient): String? {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", USER_AGENT)
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return null
            return response.body.string()
        }
    }

    companion object {
        const val LATEST_RELEASE_URL =
            "https://api.github.com/repos/AnnusShahzad/SolarXApp/releases/latest"
        private const val USER_AGENT = "SolarX-Android"
        private const val MAX_ATTEMPTS = 3
        private const val RETRY_BACKOFF_MS = 750L

        fun checkHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        fun downloadHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .callTimeout(90, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
