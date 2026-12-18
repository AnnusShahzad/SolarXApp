package io.github.annusshahzad.solarx.data

import android.annotation.SuppressLint
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager
import kotlin.coroutines.resumeWithException

/** Where the inverter lives on the local network, and the Pocket WiFi serial/password that unlocks it. */
data class InverterConnection(val host: String, val serial: String)

/**
 * Multi-model local HTTP/HTTPS client for SolaX Wi-Fi dongles.
 *
 * Supports:
 * - Automatic protocol discovery via `getModuleInfo` (HTTPS self-signed -> HTTP -> legacy fallback)
 * - Legacy login (`newParaSetting`), returning either `{code:200, data:{token}}` or `"Y..."`
 * - Optional AES-128-CBC body encryption when `encryption == 1`
 * - G5 v3.0 login (`optType=login`) + JSON Base64 `readRealTimeData` (with `inv.data` & `inv.err` decoding)
 *   and G5 `text/plain` `ReadRealTimeData` fallback
 * - Lockout-safe handling of `401` and `403` (`attempts` / `lock`) with zero automatic retries
 * - Alarm history retrieval via `historyAlarm`
 */
class InverterClient(
    private val http: OkHttpClient = defaultHttpClient(),
    private val catalog: InverterCatalog? = null,
    private val probeHttpsFirst: Boolean = true,
) {
    /**
     * Discovers the dongle's local protocol generation and establishes an authenticated [LocalSession].
     *
     * Throws [AuthException] on rejected credentials or lockout (never retries credentials),
     * and [IOException] on network/transport errors.
     */
    suspend fun connect(connection: InverterConnection): LocalSession {
        val candidates = candidateUrls(connection.host, probeHttpsFirst)
        if (candidates.isEmpty()) throw IOException("Invalid inverter address: ${connection.host}")

        var discoveredUrl: HttpUrl? = null
        var moduleInfo: ModuleInfo? = null
        var lastError: IOException? = null

        for (candidate in candidates) {
            try {
                val raw = executePost(
                    url = candidate,
                    body = FormBody.Builder().add("optType", "getModuleInfo").build(),
                    token = null,
                )
                val parsed = parseModuleInfo(raw)
                if (parsed != null) {
                    discoveredUrl = candidate
                    moduleInfo = parsed
                    break
                }
                // Endpoint responded HTTP 200 but without getModuleInfo payload (very old firmware).
                discoveredUrl = candidate
                break
            } catch (e: IOException) {
                lastError = e
            }
        }

        val activeUrl = discoveredUrl ?: candidates.lastOrNull()
            ?: throw (lastError ?: IOException("Unable to reach inverter at ${connection.host}"))

        val version = moduleInfo?.version.orEmpty()
        val encryption = moduleInfo?.encryption == true
        val aesKey = if (encryption) LocalCrypto.deriveKey(connection.serial) else null

        return when (version) {
            "3.0" -> loginG5(activeUrl, connection, moduleInfo!!)
            else -> loginLegacy(activeUrl, connection, moduleInfo, encryption, aesKey)
        }
    }

    /** Legacy convenience wrapper matching the original single-call API. */
    suspend fun verifySerial(connection: InverterConnection): Boolean = try {
        connect(connection)
        true
    } catch (_: AuthException) {
        false
    }

    /**
     * Reads one real-time [InverterSnapshot] using the negotiated [session] protocol.
     *
     * Never retries on [AuthException] (`401` / `403`).
     */
    suspend fun readSnapshot(session: LocalSession, connection: InverterConnection): InverterSnapshot {
        return when (session.protocolMode) {
            ProtocolMode.G5_JSON -> readG5JsonSnapshot(session, connection)
            ProtocolMode.G5_TEXT -> readTextOrLegacySnapshot(session, connection, textPlain = true)
            else -> readTextOrLegacySnapshot(session, connection, textPlain = false)
        }
    }

    /** Backwards-compatible legacy read helper used by older callers/tests. */
    suspend fun readRealTimeData(connection: InverterConnection): InverterReading {
        val url = urlFor(connection.host) ?: throw IOException("Invalid inverter address: ${connection.host}")
        val body = executePost(
            url = url,
            body = FormBody.Builder()
                .add("optType", "ReadRealTimeData")
                .add("pwd", connection.serial)
                .build(),
            token = null,
        )
        return parseRealTimeData(body)
    }

    /**
     * Queries `optType=historyAlarm` on the local dongle and maps fault codes through [InverterCatalog].
     * Returns an empty list if the firmware reports no alarms or does not expose the endpoint.
     */
    suspend fun readAlarmHistory(
        session: LocalSession,
        connection: InverterConnection,
        inverterType: Int = session.inverterTypeHint ?: InverterCatalog.DEFAULT_FALLBACK_TYPE,
    ): List<AlarmEntry> {
        val raw = sendLegacyOperation(
            session = session,
            params = linkedMapOf(
                "optType" to "historyAlarm",
                "pwd" to connection.serial,
            ),
        )
        checkJsonAuthFailure(raw)
        return parseAlarmHistory(raw, inverterType, catalog)
    }

    private suspend fun loginG5(
        url: HttpUrl,
        connection: InverterConnection,
        info: ModuleInfo,
    ): LocalSession {
        val raw = executePost(
            url = url,
            body = FormBody.Builder()
                .add("optType", "login")
                .add("pwd", connection.serial)
                .build(),
            token = null,
        )
        val trimmed = raw.trim()
        val json = runCatching { JSONObject(trimmed) }.getOrNull()
        if (json != null) {
            checkJsonAuthFailure(json)
            val code = json.optInt("code", -1)
            if (code == 200) {
                val token = json.optJSONObject("data")?.optString("token")?.takeIf { it.isNotBlank() }
                    ?: json.optString("token").takeIf { it.isNotBlank() }
                return LocalSession(
                    baseUrl = url,
                    protocolMode = ProtocolMode.G5_JSON,
                    token = token,
                    encryptionEnabled = false,
                    inverterTypeHint = info.inverterType,
                    inverterSnHint = info.inverterSn,
                    moduleSnHint = info.moduleSn.ifBlank { connection.serial },
                    batterySys = info.batterySys,
                    localUpgrade = info.localUpgrade,
                    changePwdRecommended = json.optInt("changePwd", 0) == 1,
                )
            }
            throw AuthException.InvalidCredentials(
                attemptsRemaining = if (json.has("attempts")) json.optInt("attempts") else null,
                lockMinutes = json.optInt("lock", 0),
            )
        }
        if (trimmed.startsWith("Y")) {
            return LocalSession(
                baseUrl = url,
                protocolMode = ProtocolMode.G5_TEXT,
                inverterTypeHint = info.inverterType,
                inverterSnHint = info.inverterSn,
                moduleSnHint = info.moduleSn.ifBlank { connection.serial },
                batterySys = info.batterySys,
                localUpgrade = info.localUpgrade,
            )
        }
        throw AuthException.InvalidCredentials()
    }

    private suspend fun loginLegacy(
        url: HttpUrl,
        connection: InverterConnection,
        info: ModuleInfo?,
        encryption: Boolean,
        aesKey: ByteArray?,
    ): LocalSession {
        val plainQuery = buildLegacyQuery(
            params = linkedMapOf(
                "optType" to "newParaSetting",
                "subOption" to "pwd",
                "Value" to connection.serial,
            ),
            encodeValues = !encryption,
        )
        val rawResponse = if (encryption && aesKey != null) {
            val encrypted = LocalCrypto.encrypt(plainQuery, aesKey)
            val resp = executePost(
                url = url,
                body = encrypted.toRequestBody(FORM_MEDIA_TYPE),
                token = null,
            )
            decryptIfNeeded(resp, aesKey)
        } else {
            executePost(
                url = url,
                body = plainQuery.toRequestBody(FORM_MEDIA_TYPE),
                token = null,
            )
        }

        val trimmed = rawResponse.trim()
        val mode = when {
            info?.version == "2.0" -> ProtocolMode.MINI_V2
            encryption -> ProtocolMode.LEGACY_ENCRYPTED
            url.isHttps -> ProtocolMode.LEGACY_HTTPS
            else -> ProtocolMode.LEGACY_HTTP
        }

        val json = runCatching { JSONObject(trimmed) }.getOrNull()
        if (json != null) {
            checkJsonAuthFailure(json)
            val code = json.optInt("code", -1)
            if (code == 200) {
                val token = json.optJSONObject("data")?.optString("token")?.takeIf { it.isNotBlank() }
                    ?: json.optString("token").takeIf { it.isNotBlank() }
                return LocalSession(
                    baseUrl = url,
                    protocolMode = mode,
                    token = token,
                    encryptionEnabled = encryption,
                    aesKey = aesKey,
                    inverterTypeHint = info?.inverterType,
                    inverterSnHint = info?.inverterSn.orEmpty(),
                    moduleSnHint = info?.moduleSn?.ifBlank { connection.serial } ?: connection.serial,
                    batterySys = info?.batterySys == true,
                    localUpgrade = info?.localUpgrade == true,
                    changePwdRecommended = json.optInt("changePwd", 0) == 1,
                )
            }
            throw AuthException.InvalidCredentials(
                attemptsRemaining = if (json.has("attempts")) json.optInt("attempts") else null,
                lockMinutes = json.optInt("lock", 0),
            )
        }

        if (trimmed.startsWith("Y")) {
            return LocalSession(
                baseUrl = url,
                protocolMode = mode,
                token = null,
                encryptionEnabled = encryption,
                aesKey = aesKey,
                inverterTypeHint = info?.inverterType,
                inverterSnHint = info?.inverterSn.orEmpty(),
                moduleSnHint = info?.moduleSn?.ifBlank { connection.serial } ?: connection.serial,
                batterySys = info?.batterySys == true,
                localUpgrade = info?.localUpgrade == true,
            )
        }
        throw AuthException.InvalidCredentials()
    }

    private suspend fun readG5JsonSnapshot(
        session: LocalSession,
        connection: InverterConnection,
    ): InverterSnapshot {
        val payload = JSONObject().apply {
            put("optType", "readRealTimeData")
            put("target", 255)
            if (!session.token.isNullOrBlank()) put("token", session.token)
        }.toString()

        val raw = executePost(
            url = session.baseUrl,
            body = payload.toRequestBody(JSON_MEDIA_TYPE),
            token = session.token,
        )
        val json = runCatching { JSONObject(raw) }.getOrNull()
        if (json != null) {
            checkJsonAuthFailure(json)
            val dataObj = json.optJSONObject("data")
            val invObj = dataObj?.optJSONObject("inv")
            val dataB64 = invObj?.optString("data")?.takeIf { it.isNotBlank() }
            if (json.optInt("code", -1) == 200 && dataB64 != null) {
                val registers = decodeBase64Uint16LE(dataB64)
                val type = session.inverterTypeHint ?: InverterCatalog.DEFAULT_FALLBACK_TYPE
                val errB64 = invObj.optString("err").takeIf { it.isNotBlank() }
                val alarms = if (errB64 != null) {
                    decodeG5AlarmPacket(errB64, type, catalog)
                } else {
                    emptyList()
                }
                return decodeRegistersToSnapshot(
                    registers = registers,
                    inverterType = type,
                    transportType = 1,
                    inverterSn = session.inverterSnHint,
                    moduleSn = session.moduleSnHint.ifBlank { connection.serial },
                    dspVersion = "",
                    armVersion = "",
                    protocolMode = ProtocolMode.G5_JSON,
                    activeAlarms = alarms,
                )
            }
        }

        // Some G5 devices expose ReadRealTimeData via text/plain instead of JSON Base64.
        return readTextOrLegacySnapshot(session, connection, textPlain = true)
    }

    private suspend fun readTextOrLegacySnapshot(
        session: LocalSession,
        connection: InverterConnection,
        textPlain: Boolean,
    ): InverterSnapshot {
        val raw = if (textPlain) {
            val body = "optType=ReadRealTimeData&pwd=${connection.serial}"
            executePost(
                url = session.baseUrl,
                body = body.toRequestBody(TEXT_MEDIA_TYPE),
                token = session.token,
            )
        } else {
            sendLegacyOperation(
                session = session,
                params = linkedMapOf(
                    "optType" to "ReadRealTimeData",
                    "pwd" to connection.serial,
                ),
            )
        }
        return parseLegacyRealTimeSnapshot(raw, session, connection)
    }

    private suspend fun sendLegacyOperation(
        session: LocalSession,
        params: LinkedHashMap<String, String>,
    ): String {
        val query = buildLegacyQuery(params, encodeValues = !session.encryptionEnabled)
        return if (session.encryptionEnabled && session.aesKey != null) {
            val encrypted = LocalCrypto.encrypt(query, session.aesKey)
            val resp = executePost(
                url = session.baseUrl,
                body = encrypted.toRequestBody(FORM_MEDIA_TYPE),
                token = session.token,
            )
            decryptIfNeeded(resp, session.aesKey)
        } else {
            executePost(
                url = session.baseUrl,
                body = query.toRequestBody(FORM_MEDIA_TYPE),
                token = session.token,
            )
        }
    }

    private fun parseLegacyRealTimeSnapshot(
        raw: String,
        session: LocalSession,
        connection: InverterConnection,
    ): InverterSnapshot {
        val json = try {
            JSONObject(raw)
        } catch (e: JSONException) {
            throw IOException("Unexpected real-time data response", e)
        }
        checkJsonAuthFailure(json)

        val dataArray = json.optJSONArray("Data")
            ?: throw IOException("Real-time response missing Data array")
        val registers = IntArray(dataArray.length()) { i -> dataArray.optInt(i, 0) }
        if (registers.isEmpty()) throw IOException("Real-time response returned empty Data array")

        val info = json.optJSONArray("Information")
        val infoType = info?.optInt(1, 0)?.takeIf { it > 0 }
        val jsonType = json.optInt("type", 0).takeIf { it > 0 }
        val inverterType = infoType ?: jsonType ?: session.inverterTypeHint ?: InverterCatalog.DEFAULT_FALLBACK_TYPE
        val transportType = info?.optInt(9, 1) ?: 1
        val inverterSn = info?.optString(2)?.takeIf { it.isNotBlank() } ?: session.inverterSnHint
        val moduleSn = json.optString("SN").ifBlank {
            json.optString("sn").ifBlank { session.moduleSnHint.ifBlank { connection.serial } }
        }
        val dspVersion = formatInfoVersion(info, 4)
        val armVersion = formatInfoVersion(info, 6).ifBlank { json.optString("ver") }

        return decodeRegistersToSnapshot(
            registers = registers,
            inverterType = inverterType,
            transportType = transportType,
            inverterSn = inverterSn,
            moduleSn = moduleSn,
            dspVersion = dspVersion,
            armVersion = armVersion,
            protocolMode = session.protocolMode,
            activeAlarms = emptyList(),
        )
    }

    private fun decodeRegistersToSnapshot(
        registers: IntArray,
        inverterType: Int,
        transportType: Int,
        inverterSn: String,
        moduleSn: String,
        dspVersion: String,
        armVersion: String,
        protocolMode: ProtocolMode,
        activeAlarms: List<AlarmEntry>,
    ): InverterSnapshot {
        if (catalog != null) {
            return catalog.decodeSnapshot(
                registers = registers,
                inverterType = inverterType,
                transportType = transportType,
                inverterSn = inverterSn,
                moduleSn = moduleSn,
                dspVersion = dspVersion,
                armVersion = armVersion,
                protocolMode = protocolMode,
                activeAlarms = activeAlarms,
            )
        }
        val legacy = InverterReading.fromRealTimeData(registers.toList())
        return legacy.toSnapshot().copy(
            inverterType = inverterType,
            inverterSn = inverterSn,
            moduleSn = moduleSn,
            dspVersion = dspVersion,
            armVersion = armVersion,
            protocolMode = protocolMode,
            activeAlarms = activeAlarms,
        )
    }

    private suspend fun executePost(
        url: HttpUrl,
        body: RequestBody,
        token: String?,
    ): String {
        val builder = Request.Builder()
            .url(url)
            .post(body)
            .header("Connection", "keep-alive")
        if (!token.isNullOrBlank()) {
            builder.header("token", token)
        }
        return http.newCall(builder.build()).await()
    }

    private suspend fun Call.await(): String = suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)

            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use { res ->
                        val text = res.body.string()
                        if (res.code == 401) throw AuthException.SessionExpired()
                        if (res.code == 403) {
                            runCatching { JSONObject(text) }.getOrNull()?.let { checkJsonAuthFailure(it) }
                            throw AuthException.InvalidCredentials()
                        }
                        if (!res.isSuccessful) throw IOException("Inverter responded with HTTP ${res.code}")
                        text
                    }
                }
                continuation.resumeWith(result)
            }
        })
    }

    companion object {
        private val FORM_MEDIA_TYPE = "application/x-www-form-urlencoded; charset=utf-8".toMediaType()
        private val TEXT_MEDIA_TYPE = "text/plain; charset=utf-8".toMediaType()
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        /**
         * LAN-tuned OkHttpClient that accepts the SolaX dongle's self-signed HTTPS certificate
         * (required by newer firmware over local LAN per Findings.md section 3.1).
         */
        @SuppressLint("CustomX509TrustManager", "TrustAllX509TrustManager", "BadHostnameVerifier")
        fun defaultHttpClient(): OkHttpClient {
            val trustAll = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
                override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val sslContext = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf(trustAll), SecureRandom())
            }
            return OkHttpClient.Builder()
                .sslSocketFactory(sslContext.socketFactory, trustAll)
                .hostnameVerifier { _, _ -> true }
                .connectTimeout(5, TimeUnit.SECONDS)
                .readTimeout(10, TimeUnit.SECONDS)
                .callTimeout(15, TimeUnit.SECONDS)
                .build()
        }

        /**
         * Returns the dongle's base URL for an address such as `192.168.10.10`, `https://192.168.100.13`,
         * or `192.168.10.10:8080`, or null if the address is not valid.
         */
        fun urlFor(host: String): HttpUrl? {
            val trimmed = host.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
            val hasScheme = trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            val candidate = if (hasScheme) {
                val withoutScheme = trimmed.substringAfter("://")
                if (withoutScheme.isEmpty() || '/' in withoutScheme) return null
                "$trimmed/"
            } else {
                if ('/' in trimmed) return null
                "http://$trimmed/"
            }
            return candidate.toHttpUrlOrNull()
        }

        internal fun candidateUrls(host: String, probeHttpsFirst: Boolean): List<HttpUrl> {
            val trimmed = host.trim()
            if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return emptyList()
            if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                return listOfNotNull(urlFor(trimmed))
            }
            if ('/' in trimmed) return emptyList()
            val https = "https://$trimmed/".toHttpUrlOrNull()
            val http = "http://$trimmed/".toHttpUrlOrNull()
            return if (probeHttpsFirst) {
                listOfNotNull(https, http)
            } else {
                listOfNotNull(http, https)
            }
        }

        internal fun parseRealTimeData(body: String): InverterReading {
            try {
                val data = JSONObject(body).getJSONArray("Data")
                return InverterReading.fromRealTimeData(List(data.length()) { data.getInt(it) })
            } catch (e: JSONException) {
                throw IOException("Unexpected real-time data response", e)
            }
        }

        internal fun parseModuleInfo(raw: String): ModuleInfo? {
            val json = runCatching { JSONObject(raw.trim()) }.getOrNull() ?: return null
            if (json.optInt("code", -1) != 200) return null
            val data = json.optJSONObject("data") ?: return null
            val firstInv = data.optJSONArray("inverters")?.optJSONObject(0)
            val invType = firstInv?.let {
                when {
                    it.has("type") && !it.isNull("type") -> it.optInt("type")
                    it.has("deviceType") && !it.isNull("deviceType") -> it.optInt("deviceType")
                    else -> null
                }
            }?.takeIf { it > 0 }
            return ModuleInfo(
                version = data.optString("version", ""),
                encryption = data.optInt("encryption", 0) == 1,
                batterySys = data.optInt("batterySys", 0) == 1,
                isMaster = data.optInt("isMaster", 0) == 1,
                localUpgrade = data.optInt("localUpgrade", 0) == 1,
                inverterType = invType,
                inverterSn = firstInv?.optString("sn", "").orEmpty(),
                moduleSn = data.optString("sn", ""),
            )
        }

        internal fun checkJsonAuthFailure(raw: String) {
            runCatching { JSONObject(raw.trim()) }.getOrNull()?.let { checkJsonAuthFailure(it) }
        }

        internal fun checkJsonAuthFailure(json: JSONObject) {
            val code = json.optInt("code", -1)
            val lock = json.optInt("lock", 0)
            if (lock > 0) throw AuthException.LockedOut(lock)
            when (code) {
                401 -> throw AuthException.SessionExpired()
                403 -> throw AuthException.InvalidCredentials(
                    attemptsRemaining = if (json.has("attempts")) json.optInt("attempts") else null,
                    lockMinutes = lock,
                )
            }
        }

        /** Decodes a Base64-encoded little-endian uint16 register buffer (`G5 inv.data`). */
        internal fun decodeBase64Uint16LE(base64: String): IntArray {
            val bytes = try {
                Base64.getDecoder().decode(base64.trim())
            } catch (e: IllegalArgumentException) {
                throw IOException("Invalid Base64 register payload", e)
            }
            if (bytes.isEmpty() || bytes.size % 2 != 0) {
                throw IOException("G5 register payload must contain complete uint16 values (got ${bytes.size} bytes)")
            }
            return IntArray(bytes.size / 2) { i ->
                (bytes[i * 2].toInt() and 0xFF) or ((bytes[i * 2 + 1].toInt() and 0xFF) shl 8)
            }
        }

        /**
         * Decodes G5 `inv.err` Base64 alarm packet (Findings.md section 9.2 & `json-realtime.js`).
         * Header: byte0 = 7, uint16 LE length = size - 3, byte3 = count,
         * followed by `count` entries of `(mainCode: uint16 LE, subCode: uint16 LE)`.
         */
        internal fun decodeG5AlarmPacket(
            base64: String,
            inverterType: Int,
            catalog: InverterCatalog?,
        ): List<AlarmEntry> {
            val bytes = runCatching { Base64.getDecoder().decode(base64.trim()) }.getOrNull()
                ?: return emptyList()
            if (bytes.size < 6) return emptyList()
            if ((bytes[0].toInt() and 0xFF) != 7) return emptyList()
            val declaredLen = (bytes[1].toInt() and 0xFF) or ((bytes[2].toInt() and 0xFF) shl 8)
            if (declaredLen != bytes.size - 3) return emptyList()
            val count = bytes[3].toInt() and 0xFF
            if (4 + count * 4 + 2 > bytes.size) return emptyList()
            return List(count) { i ->
                val offset = 4 + i * 4
                val mainCode = (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)
                val subCode = (bytes[offset + 2].toInt() and 0xFF) or ((bytes[offset + 3].toInt() and 0xFF) shl 8)
                val desc = catalog?.faultDescription(inverterType, mainCode) ?: "Alarm #$mainCode"
                AlarmEntry(
                    code = mainCode,
                    subCode = subCode,
                    description = desc,
                    active = true,
                )
            }
        }

        internal fun parseAlarmHistory(
            raw: String,
            inverterType: Int,
            catalog: InverterCatalog?,
        ): List<AlarmEntry> {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return emptyList()

            val array: JSONArray = when {
                trimmed.startsWith("[") -> runCatching { JSONArray(trimmed) }.getOrNull()
                trimmed.startsWith("{") -> {
                    val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: return emptyList()
                    obj.optJSONArray("data")
                        ?: obj.optJSONArray("Data")
                        ?: obj.optJSONArray("rows")
                        ?: obj.optJSONArray("alarms")
                        ?: obj.optJSONArray("list")
                }
                else -> null
            } ?: return emptyList()

            return buildList {
                for (i in 0 until array.length()) {
                    val item = array.opt(i)
                    when (item) {
                        is JSONObject -> {
                            val code = item.optInt(
                                "code",
                                item.optInt(
                                    "errorCode",
                                    item.optInt("alarmCode", item.optInt("faultCode", -1))
                                )
                            )
                            val subCode = item.optInt("subCode", 0)
                            val rawMessage = item.optString("message").ifBlank {
                                item.optString("errorMessage").ifBlank {
                                    item.optString("alarmName").ifBlank { item.optString("name") }
                                }
                            }
                            val time = item.optString("time").ifBlank {
                                item.optString("occurTime").ifBlank {
                                    item.optString("timestamp").ifBlank { item.optString("date") }
                                }
                            }
                            val description = rawMessage.ifBlank {
                                if (code >= 0) {
                                    catalog?.faultDescription(inverterType, code) ?: "Fault #$code"
                                } else {
                                    "Unknown alarm"
                                }
                            }
                            if (code >= 0 || rawMessage.isNotBlank()) {
                                add(
                                    AlarmEntry(
                                        code = code.coerceAtLeast(0),
                                        subCode = subCode,
                                        description = description,
                                        timestamp = time,
                                        active = false,
                                    )
                                )
                            }
                        }
                        is Number -> {
                            val code = item.toInt()
                            if (code > 0) {
                                add(
                                    AlarmEntry(
                                        code = code,
                                        description = catalog?.faultDescription(inverterType, code) ?: "Fault #$code",
                                        active = false,
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }

        private fun buildLegacyQuery(
            params: LinkedHashMap<String, String>,
            encodeValues: Boolean,
        ): String = params.entries.joinToString("&") { (k, v) ->
            val key = URLEncoder.encode(k, "UTF-8")
            val value = if (encodeValues) URLEncoder.encode(v, "UTF-8") else v
            "$key=$value"
        }

        private fun decryptIfNeeded(raw: String, key: ByteArray): String {
            val trimmed = raw.trim()
            if (trimmed.startsWith("{") || trimmed.startsWith("[") || trimmed.startsWith("Y")) {
                return trimmed
            }
            return runCatching { LocalCrypto.decrypt(trimmed, key) }.getOrDefault(trimmed)
        }

        private fun formatInfoVersion(info: JSONArray?, index: Int): String {
            if (info == null || index >= info.length() || info.isNull(index)) return ""
            val value = info.opt(index)
            return when (value) {
                is Number -> String.format(java.util.Locale.US, "%.2f", value.toDouble())
                is String -> value.trim()
                else -> ""
            }
        }
    }
}
