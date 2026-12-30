package io.github.annusshahzad.solarx.data

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

class InverterClientTest {

    private lateinit var server: MockWebServer
    private lateinit var catalog: InverterCatalog
    private lateinit var client: InverterClient
    private lateinit var connection: InverterConnection

    @Before
    fun setUp() {
        fun readAsset(name: String): String {
            val candidates = listOf(File("src/main/assets/$name"), File("app/src/main/assets/$name"))
            return candidates.first { it.exists() }.readText(Charsets.UTF_8)
        }
        catalog = InverterCatalog.fromJson(readAsset("inverter_types.json"), readAsset("capability_flags.json"))
        server = MockWebServer().apply { start() }
        client = InverterClient(http = OkHttpClient(), catalog = catalog, probeHttpsFirst = false)
        connection = InverterConnection(host = "${server.hostName}:${server.port}", serial = "SSFRXPLCGL")
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun type102RealTimeBody(solar: Int, feedInTenths: Int, batPower: Int = 0, socTenths: Int = 550): String {
        val data = MutableList(100) { 0 }.apply {
            this[9] = solar
            this[12] = 2 // Normal
            this[18] = 85 // 8.5 kWh today
            this[22] = batPower and 0xFFFF
            this[29] = feedInTenths and 0xFFFF
            this[30] = (feedInTenths ushr 16) and 0xFFFF
            this[68] = socTenths
        }
        return """{"code":200,"SN":"SSFRXPLCGL","ver":"3.006.04","type":102,"Data":$data,"Information":[6,102,"HL1060K1078003",18,2.08,0,3.12,0,0,1,1,0]}"""
    }

    @Test
    fun `legacy token login stores token and sends it in header without putting it in pwd`() = runBlocking {
        server.enqueue(MockResponse(body = """{"code":200,"data":{"version":"1.0","encryption":0,"inverters":[{"type":102,"sn":"HL1060K1078003"}]}}"""))
        server.enqueue(MockResponse(body = """{"code":200,"message":"success","changePwd":1,"data":{"token":"Ubl81vMCzJ"}}"""))
        server.enqueue(MockResponse(body = type102RealTimeBody(solar = 2_400, feedInTenths = 8_000)))

        val session = client.connect(connection)
        assertEquals("Ubl81vMCzJ", session.token)
        assertTrue(session.changePwdRecommended)
        assertEquals(ProtocolMode.LEGACY_HTTP, session.protocolMode)

        val snap = client.readSnapshot(session, connection)
        assertEquals(2_400, snap.solarW)
        assertEquals(800, snap.feedInW)
        assertEquals(55, snap.battery?.socPercent)
        assertEquals("X1-Hybrid-LV", snap.familyName)

        val infoReq = server.takeRequest()
        assertEquals("optType=getModuleInfo", infoReq.body?.utf8())
        val loginReq = server.takeRequest()
        assertEquals("optType=newParaSetting&subOption=pwd&Value=SSFRXPLCGL", loginReq.body?.utf8())
        val readReq = server.takeRequest()
        assertEquals("Ubl81vMCzJ", readReq.headers["token"])
        assertEquals("optType=ReadRealTimeData&pwd=SSFRXPLCGL", readReq.body?.utf8())
    }

    @Test
    fun `legacy plain Y login works when getModuleInfo is unsupported`() = runBlocking {
        server.enqueue(MockResponse(body = "")) // old firmware does not recognize getModuleInfo
        server.enqueue(MockResponse(body = "Y"))
        server.enqueue(MockResponse(body = type102RealTimeBody(solar = 1_200, feedInTenths = -3_600)))

        val session = client.connect(connection)
        assertNull(session.token)
        val snap = client.readSnapshot(session, connection)
        assertEquals(1_200, snap.solarW)
        assertEquals(-360, snap.feedInW)
    }

    @Test
    fun `AES encryption encrypts login and realtime bodies and decrypts responses`() = runBlocking {
        val key = LocalCrypto.deriveKey(connection.serial)
        val encryptedLoginResp = LocalCrypto.encrypt("""{"code":200,"data":{"token":"ENC_TOK"}}""", key)
        val encryptedRtResp = LocalCrypto.encrypt(type102RealTimeBody(solar = 3_100, feedInTenths = 5_000), key)

        server.enqueue(MockResponse(body = """{"code":200,"data":{"version":"1.0","encryption":1}}"""))
        server.enqueue(MockResponse(body = encryptedLoginResp))
        server.enqueue(MockResponse(body = encryptedRtResp))

        val session = client.connect(connection)
        assertTrue(session.encryptionEnabled)
        assertEquals(ProtocolMode.LEGACY_ENCRYPTED, session.protocolMode)
        assertEquals("ENC_TOK", session.token)

        val snap = client.readSnapshot(session, connection)
        assertEquals(3_100, snap.solarW)
        assertEquals(500, snap.feedInW)

        server.takeRequest() // getModuleInfo
        val encLoginReq = server.takeRequest().body!!.utf8()
        assertEquals("optType=newParaSetting&subOption=pwd&Value=SSFRXPLCGL", LocalCrypto.decrypt(encLoginReq, key))
        val encRtReq = server.takeRequest()
        assertEquals("ENC_TOK", encRtReq.headers["token"])
        assertEquals("optType=ReadRealTimeData&pwd=SSFRXPLCGL", LocalCrypto.decrypt(encRtReq.body!!.utf8(), key))
    }

    @Test
    fun `G5 version 3_0 uses optType login and decodes Base64 inv_data and inv_err`() = runBlocking {
        server.enqueue(
            MockResponse(
                body = """{"code":200,"data":{"version":"3.0","encryption":0,"inverters":[{"type":102,"sn":"G5INV001"}]}}"""
            )
        )
        server.enqueue(MockResponse(body = """{"code":200,"data":{"token":"G5TOKEN"}}"""))

        val regs = IntArray(80)
        regs[9] = 1_500
        regs[12] = 2
        regs[68] = 740 // 74.0%
        val regBytes = ByteBuffer.allocate(regs.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            regs.forEach { putShort(it.toShort()) }
        }.array()
        val dataB64 = Base64.getEncoder().encodeToString(regBytes)

        // Alarm packet: header=7, len=7 (10-3), count=1, mainCode=1 (Isolation Fault), subCode=0, extraLen=0
        val errBytes = ByteBuffer.allocate(10).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(7)
            putShort(7)
            put(1)
            putShort(1)
            putShort(0)
            putShort(0)
        }.array()
        val errB64 = Base64.getEncoder().encodeToString(errBytes)

        server.enqueue(
            MockResponse(
                body = """{"code":200,"data":{"inv":{"data":"$dataB64","err":"$errB64","info":"AA=="},"module":{"info":"AA=="}}}"""
            )
        )

        val session = client.connect(connection)
        assertEquals(ProtocolMode.G5_JSON, session.protocolMode)
        assertEquals("G5TOKEN", session.token)

        val snap = client.readSnapshot(session, connection)
        assertEquals(1_500, snap.solarW)
        assertEquals(74, snap.battery?.socPercent)
        assertEquals(1, snap.activeAlarms.size)
        assertEquals("Isolation Fault", snap.activeAlarms[0].description)

        server.takeRequest() // getModuleInfo
        val loginReq = server.takeRequest()
        assertEquals("optType=login&pwd=SSFRXPLCGL", loginReq.body?.utf8())
        val rtReq = server.takeRequest()
        assertTrue(rtReq.body!!.utf8().contains("\"readRealTimeData\""))
        assertTrue(rtReq.body!!.utf8().contains("\"G5TOKEN\""))
    }

    @Test
    fun `403 rejection and lockout throw AuthException immediately without retrying`() = runBlocking {
        server.enqueue(MockResponse(body = """{"code":200,"data":{"version":"1.0","encryption":0}}"""))
        server.enqueue(MockResponse(body = """{"code":403,"message":"failed","attempts":3,"lock":0}"""))

        try {
            client.connect(connection)
            fail("Expected InvalidCredentials")
        } catch (e: AuthException.InvalidCredentials) {
            assertEquals(3, e.attemptsRemaining)
            assertEquals(0, e.lockMinutes)
        }
        // Exactly 2 requests (getModuleInfo + 1 login attempt) — zero retries!
        assertEquals(2, server.requestCount)

        server.enqueue(MockResponse(body = """{"code":200,"data":{"version":"3.0","encryption":0}}"""))
        server.enqueue(MockResponse(body = """{"code":403,"message":"locked","attempts":0,"lock":30}"""))
        try {
            client.connect(connection)
            fail("Expected LockedOut")
        } catch (e: AuthException.LockedOut) {
            assertEquals(30, e.lockMinutes)
        }
        assertEquals(4, server.requestCount)
    }

    @Test
    fun `session expiry reconnects once while rejected credentials halt`() {
        assertEquals(
            SessionRecoveryAction.ReconnectOnce,
            sessionRecoveryAction(AuthException.SessionExpired()),
        )
        assertEquals(
            SessionRecoveryAction.Halt,
            sessionRecoveryAction(AuthException.InvalidCredentials()),
        )
        assertEquals(
            SessionRecoveryAction.Halt,
            sessionRecoveryAction(AuthException.LockedOut(30)),
        )
    }

    @Test
    fun `401 on realtime polling throws SessionExpired`() = runBlocking {
        val session = LocalSession(
            baseUrl = InverterClient.urlFor(connection.host)!!,
            protocolMode = ProtocolMode.LEGACY_HTTP,
            token = "EXPIRED",
        )
        server.enqueue(MockResponse(body = """{"code":401,"message":"expired"}"""))
        try {
            client.readSnapshot(session, connection)
            fail("Expected SessionExpired")
        } catch (_: AuthException.SessionExpired) {
            // expected
        }
    }

    @Test
    fun `readAlarmHistory parses dongle alarm records and maps fault codes`() = runBlocking {
        val session = LocalSession(
            baseUrl = InverterClient.urlFor(connection.host)!!,
            protocolMode = ProtocolMode.LEGACY_HTTP,
            token = "TOK",
            inverterTypeHint = 102,
        )
        server.enqueue(
            MockResponse(
                body = """{"code":200,"data":[{"errorCode":1,"time":"2026-12-18 06:30:00"},{"errorCode":247,"time":"2026-12-17 22:15:00"}]}"""
            )
        )
        val alarms = client.readAlarmHistory(session, connection, 102)
        assertEquals(2, alarms.size)
        assertEquals("Isolation Fault", alarms[0].description)
        assertEquals("BMS LOST", alarms[1].description)
        assertEquals("optType=historyAlarm&pwd=SSFRXPLCGL", server.takeRequest().body?.utf8())
    }

    @Test
    fun `urlFor accepts bare IP, host with port, and explicit http or https schemes`() {
        assertNotNull(InverterClient.urlFor("192.168.10.10"))
        assertNotNull(InverterClient.urlFor("192.168.1.50:8080"))
        assertNotNull(InverterClient.urlFor("https://192.168.100.13"))
        assertNotNull(InverterClient.urlFor("http://inverter.local"))
        assertNull(InverterClient.urlFor(""))
        assertNull(InverterClient.urlFor("192.168.1.50/path"))
        assertNull(InverterClient.urlFor("192.168. 1.50"))
        assertNull(InverterClient.urlFor("http://"))
        assertFalse(InverterClient.candidateUrls("192.168.10.10", probeHttpsFirst = true).isEmpty())
    }
}
