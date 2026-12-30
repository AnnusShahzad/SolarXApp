package io.github.annusshahzad.solarx.update

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class UpdateLogicTest {

    private lateinit var server: MockWebServer
    private val http = OkHttpClient()

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        server.close()
    }

    @Test
    fun `ABI picker prefers the first supported ABI asset`() {
        val assets = listOf(
            GithubAsset("SolarX-1.4.0-x86.apk", "https://example/x86", 1, null),
            GithubAsset("SolarX-1.4.0-arm64-v8a.apk", "https://example/arm64", 1, null),
            GithubAsset("SolarX-1.4.0-armeabi-v7a.apk", "https://example/v7a", 1, null),
        )
        val picked = AbiApkSelector.pick(assets, listOf("arm64-v8a", "armeabi-v7a"), "1.4.0")
        assertEquals("SolarX-1.4.0-arm64-v8a.apk", picked?.name)
    }

    @Test
    fun `checksum mismatch is rejected`() {
        val bytes = "solarx-apk".toByteArray()
        val good = Checksums.sha256Hex(bytes)
        assertTrue(Checksums.matches(bytes, good))
        assertTrue(Checksums.matches(bytes, "sha256:$good"))
        assertFalse(Checksums.matches(bytes, "0".repeat(64)))
        assertEquals(
            good,
            Checksums.parseSha256Sums("$good  SolarX-1.4.0-arm64-v8a.apk\n", "SolarX-1.4.0-arm64-v8a.apk"),
        )
    }

    @Test
    fun `offline update check returns no error`() {
        server.enqueue(MockResponse(code = 503, body = "unavailable"))
        val client = GithubUpdateClient(
            http = http,
            checkHttp = http,
            latestUrl = server.url("/releases/latest").toString(),
        )
        assertNull(client.fetchLatest())
    }

    @Test
    fun `unreachable host is treated as no update`() {
        val client = GithubUpdateClient(
            http = http,
            checkHttp = http,
            latestUrl = "http://127.0.0.1:1/releases/latest",
        )
        assertNull(client.fetchLatest())
    }

    @Test
    fun `parses a newer GitHub release`() {
        val json = """
            {
              "tag_name": "v1.4.0",
              "assets": [
                {
                  "name": "SolarX-1.4.0-arm64-v8a.apk",
                  "browser_download_url": "https://example/arm64.apk",
                  "size": 1200,
                  "digest": "sha256:${"ab".repeat(32)}"
                }
              ]
            }
        """.trimIndent()
        val release = GithubReleaseParser.parse(json)
        assertNotNull(release)
        assertEquals("1.4.0", release!!.versionName)
        assertTrue(AppVersion.isRemoteNewer("1.4.0", "1.3.0", 10300))
        assertFalse(AppVersion.isRemoteNewer("1.3.0", "1.3.0", 10300))
    }

    @Test
    fun `download rejects a checksum mismatch`() {
        val payload = "not-the-real-apk"
        repeat(3) { server.enqueue(MockResponse(body = payload)) }
        val client = GithubUpdateClient(http = http, checkHttp = http)
        val dest = File.createTempFile("solarx-update", ".apk").apply { delete() }
        val asset = GithubAsset(
            name = "SolarX-1.4.0-arm64-v8a.apk",
            downloadUrl = server.url("/apk").toString(),
            sizeBytes = payload.length.toLong(),
            digest = null,
        )
        assertFalse(client.downloadVerified(asset, dest, "0".repeat(64)))
        dest.delete()
    }
}
