package io.github.annusshahzad.solarx.data

import okhttp3.HttpUrl
import java.io.IOException

/** Capabilities reported by `optType=getModuleInfo` before login. */
data class ModuleInfo(
    val version: String,
    val encryption: Boolean,
    val batterySys: Boolean,
    val isMaster: Boolean,
    val localUpgrade: Boolean,
    val inverterType: Int?,
    val inverterSn: String,
    val moduleSn: String,
)

/**
 * Active local session negotiated with a SolaX Wi-Fi dongle.
 *
 * Keeps the resolved scheme/URL (HTTPS or HTTP), protocol generation, optional AES key,
 * and session token (sent in the `token` HTTP header, never in `pwd`).
 */
data class LocalSession(
    val baseUrl: HttpUrl,
    val protocolMode: ProtocolMode,
    val token: String? = null,
    val encryptionEnabled: Boolean = false,
    val aesKey: ByteArray? = null,
    val inverterTypeHint: Int? = null,
    val inverterSnHint: String = "",
    val moduleSnHint: String = "",
    val batterySys: Boolean = false,
    val localUpgrade: Boolean = false,
    val changePwdRecommended: Boolean = false,
    val usesHttps: Boolean = baseUrl.isHttps,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LocalSession) return false
        return baseUrl == other.baseUrl &&
            protocolMode == other.protocolMode &&
            token == other.token &&
            encryptionEnabled == other.encryptionEnabled &&
            aesKey.contentEquals(other.aesKey) &&
            inverterTypeHint == other.inverterTypeHint &&
            inverterSnHint == other.inverterSnHint &&
            moduleSnHint == other.moduleSnHint &&
            batterySys == other.batterySys &&
            localUpgrade == other.localUpgrade &&
            changePwdRecommended == other.changePwdRecommended &&
            usesHttps == other.usesHttps
    }

    override fun hashCode(): Int {
        var result = baseUrl.hashCode()
        result = 31 * result + protocolMode.hashCode()
        result = 31 * result + (token?.hashCode() ?: 0)
        result = 31 * result + encryptionEnabled.hashCode()
        result = 31 * result + (aesKey?.contentHashCode() ?: 0)
        result = 31 * result + (inverterTypeHint ?: 0)
        result = 31 * result + inverterSnHint.hashCode()
        result = 31 * result + moduleSnHint.hashCode()
        result = 31 * result + batterySys.hashCode()
        result = 31 * result + localUpgrade.hashCode()
        result = 31 * result + changePwdRecommended.hashCode()
        result = 31 * result + usesHttps.hashCode()
        return result
    }
}

/**
 * Terminal authentication or session error from the dongle.
 *
 * Per Findings.md section 2, clients MUST NOT auto-retry on these errors to avoid triggering
 * the 30-minute login lockout.
 */
sealed class AuthException(message: String) : IOException(message) {
    /** Password/serial was rejected (`403` or `"N"`). [attemptsRemaining] may be null on old firmware. */
    class InvalidCredentials(
        val attemptsRemaining: Int? = null,
        val lockMinutes: Int = 0,
    ) : AuthException("Authentication rejected (attemptsRemaining=$attemptsRemaining, lock=$lockMinutes)")

    /** Dongle login is currently locked (`lock > 0`). */
    class LockedOut(val lockMinutes: Int) :
        AuthException("Dongle login locked for $lockMinutes minutes")

    /** Existing session token expired (`401`). Caller may re-login once with saved credentials. */
    class SessionExpired : AuthException("Local inverter session expired (HTTP/code 401)")
}
