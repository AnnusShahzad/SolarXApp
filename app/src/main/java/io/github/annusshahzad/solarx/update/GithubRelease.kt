package io.github.annusshahzad.solarx.update

import org.json.JSONObject

data class GithubAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val digest: String?,
)

data class GithubRelease(
    val tagName: String,
    val versionName: String,
    val assets: List<GithubAsset>,
)

object GithubReleaseParser {
    fun parse(json: String): GithubRelease? {
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val tag = root.optString("tag_name").trim()
        if (tag.isBlank()) return null
        val versionName = tag.removePrefix("v").removePrefix("V")
        if (AppVersion.parse(versionName) == null) return null
        val assetsJson = root.optJSONArray("assets") ?: return GithubRelease(tag, versionName, emptyList())
        val assets = buildList {
            for (i in 0 until assetsJson.length()) {
                val item = assetsJson.optJSONObject(i) ?: continue
                val name = item.optString("name").trim()
                val url = item.optString("browser_download_url").trim()
                if (name.isBlank() || url.isBlank()) continue
                add(
                    GithubAsset(
                        name = name,
                        downloadUrl = url,
                        sizeBytes = item.optLong("size", -1L),
                        digest = item.optString("digest").takeIf { it.isNotBlank() },
                    ),
                )
            }
        }
        return GithubRelease(tagName = tag, versionName = versionName, assets = assets)
    }
}

object AppVersion {
    private val pattern = Regex("""(\d+)\.(\d+)\.(\d+)""")

    fun parse(versionName: String): Triple<Int, Int, Int>? {
        val match = pattern.matchEntire(versionName.trim()) ?: return null
        val (major, minor, patch) = match.destructured
        return Triple(major.toInt(), minor.toInt(), patch.toInt())
    }

    fun versionCode(versionName: String): Int? {
        val parsed = parse(versionName) ?: return null
        val (major, minor, patch) = parsed
        if (minor >= 100 || patch >= 100) return null
        return major * 10_000 + minor * 100 + patch
    }

    fun isRemoteNewer(remoteVersionName: String, localVersionName: String, localVersionCode: Int): Boolean {
        val remoteCode = versionCode(remoteVersionName) ?: return false
        val localParsed = versionCode(localVersionName)
        val local = localParsed ?: localVersionCode
        return remoteCode > local
    }
}

object AbiApkSelector {
    fun pick(
        assets: List<GithubAsset>,
        supportedAbis: List<String>,
        versionName: String,
    ): GithubAsset? {
        val apkAssets = assets.filter { it.name.endsWith(".apk", ignoreCase = true) }
        for (abi in supportedAbis) {
            val expected = "SolarX-$versionName-$abi.apk"
            apkAssets.firstOrNull { it.name.equals(expected, ignoreCase = true) }?.let { return it }
            apkAssets.firstOrNull { it.name.contains(abi, ignoreCase = true) }?.let { return it }
        }
        return apkAssets.singleOrNull { asset ->
            supportedAbis.none { abi -> asset.name.contains(abi, ignoreCase = true) }
        }
    }
}

object Checksums {
    fun normalize(digest: String?): String? {
        val raw = digest?.trim()?.lowercase().orEmpty()
        if (raw.isBlank()) return null
        val hex = raw.removePrefix("sha256:").removePrefix("sha-256:").trim()
        return hex.takeIf { it.matches(Regex("[0-9a-f]{64}")) }
    }

    fun parseSha256Sums(text: String, fileName: String): String? {
        text.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
            val parts = trimmed.split(Regex("\\s+"), limit = 2)
            if (parts.size != 2) return@forEach
            val listed = parts[1].removePrefix("*").trim()
            if (listed.equals(fileName, ignoreCase = true) || listed.endsWith("/$fileName")) {
                return normalize(parts[0])
            }
        }
        return null
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { b -> "%02x".format(b) }
    }

    fun matches(bytes: ByteArray, expected: String): Boolean {
        val want = normalize(expected) ?: return false
        return sha256Hex(bytes) == want
    }
}
