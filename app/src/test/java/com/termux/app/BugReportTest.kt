package com.termux.app

import android.util.Base64
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.KeyPairGenerator
import java.security.spec.MGF1ParameterSpec
import java.util.zip.GZIPInputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

@RunWith(RobolectricTestRunner::class)
class BugReportTest {

    @Test
    fun redactDeep_stripsUrlsIpsEmailsTokensAndProxyUris() {
        val raw = "Failed vless://uuid@example.com:443#DE at https://sub.example.com/api?token=secret123 " +
            "from 192.168.1.42 user me@example.com Cookie: sid=abc path=/data/user/0/com.agy.os/files/home"
        val out = BugReportPayloadBuilder.redactDeep(raw)
        assertFalse(out.contains("vless://"))
        assertFalse(out.contains("secret123"))
        assertFalse(out.contains("sub.example.com"))
        assertFalse(out.contains("192.168.1.42"))
        assertFalse(out.contains("me@example.com"))
        assertFalse(out.contains("sid=abc"))
        assertFalse(out.contains("/data/user/0/com.agy.os/files"))
        assertTrue(out.contains("<app_files>"))
    }

    @Test
    fun isLikelyNoise_filtersNetworkAndCancellationButKeepsCrashes() {
        assertTrue(BugReportPayloadBuilder.isLikelyNoise("proxy", CancellationException("cancelled"), ""))
        assertTrue(BugReportPayloadBuilder.isLikelyNoise("proxy", UnknownHostException("dns"), ""))
        assertTrue(BugReportPayloadBuilder.isLikelyNoise("backup", SocketTimeoutException("timeout"), ""))
        assertTrue(BugReportPayloadBuilder.isLikelyNoise("backup", RuntimeException("ENOSPC: no space left on device"), "ENOSPC: no space left"))
        assertTrue(BugReportPayloadBuilder.isLikelyNoise("proxy", IllegalArgumentException("bad"), "Failed to parse any config"))
        assertFalse(BugReportPayloadBuilder.isLikelyNoise("proxy", IllegalStateException("Xray local port timed out"), "Xray local port timed out"))
        assertFalse(BugReportPayloadBuilder.isLikelyNoise("crash", UnknownHostException("boom"), "boom"))
        assertFalse(BugReportPayloadBuilder.isLikelyNoise("manual", null, "test"))
    }

    @Test
    fun computeFingerprint_groupsSameAppFrameAndDiffersAcrossCategories() {
        val trace1 = "java.lang.IllegalStateException: boom\n    at com.termux.app.AntigravityProxyManager.start(AntigravityProxyManager.kt:880)"
        val trace2 = "java.lang.IllegalStateException: other msg\n    at com.termux.app.AntigravityProxyManager.start(AntigravityProxyManager.kt:880)"
        val fp1 = BugReportPayloadBuilder.computeFingerprint("proxy", "IllegalStateException", trace1)
        val fp2 = BugReportPayloadBuilder.computeFingerprint("proxy", "IllegalStateException", trace2)
        val fp3 = BugReportPayloadBuilder.computeFingerprint("bridge", "IllegalStateException", trace1)
        assertEquals(12, fp1.length)
        assertEquals(fp1, fp2)
        assertFalse(fp1 == fp3)
    }

    @Test
    fun buildPayloadJson_respectsPrivacyToggles() {
        val input = BugReportPayloadBuilder.ReportInput(
            category = "proxy",
            errorClass = "IllegalStateException",
            message = "Xray failed for 10.0.0.5",
            logs = listOf("line1 https://secret.example/sub", "line2 ok"),
            userNote = "email test@example.com",
            manufacturer = "Samsung",
            model = "SM-S928B",
            sdk = 35
        )
        val full = BugReportPayloadBuilder.buildPayloadJson(input, includeDeviceModel = true, includeLogs = true)
        assertEquals(1, full.getInt("schema_version"))
        assertEquals("Samsung", full.getJSONObject("device").getString("manufacturer"))
        assertEquals(2, full.getJSONArray("logs").length())
        assertFalse(full.getJSONObject("error").getString("message").contains("10.0.0.5"))
        assertFalse(full.getString("user_note").contains("test@example.com"))

        val minimal = BugReportPayloadBuilder.buildPayloadJson(input, includeDeviceModel = false, includeLogs = false)
        assertEquals("omitted", minimal.getJSONObject("device").getString("manufacturer"))
        assertEquals("omitted", minimal.getJSONObject("device").getString("model"))
        assertEquals(0, minimal.getJSONArray("logs").length())
    }

    @Test
    fun encryptEnvelope_roundTripsRsaOaepAndAesGcmAndStaysCompact() {
        val kpg = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
        val kp = kpg.generateKeyPair()
        val pubB64 = Base64.encodeToString(kp.public.encoded, Base64.NO_WRAP)

        val input = BugReportPayloadBuilder.ReportInput(
            category = "manual",
            errorClass = "ManualReport",
            message = "unit test",
            logs = List(120) { "log line $it sample payload content" }
        )
        val json = BugReportPayloadBuilder.buildPayloadJson(input).toString()
        val envStr = BugReportPayloadBuilder.encryptEnvelope(json, pubB64)
        assertTrue(envStr.toByteArray(Charsets.UTF_8).size < 8192)

        val env = JSONObject(envStr)
        assertEquals(1, env.getInt("v"))
        assertEquals("RSA-OAEP-256+A256GCM", env.getString("alg"))

        val ek = Base64.decode(env.getString("ek"), Base64.NO_WRAP)
        val iv = Base64.decode(env.getString("iv"), Base64.NO_WRAP)
        val ct = Base64.decode(env.getString("ct"), Base64.NO_WRAP)

        val rsa = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
        rsa.init(
            Cipher.DECRYPT_MODE,
            kp.private,
            OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT)
        )
        val aesKey = rsa.doFinal(ek)
        val aes = Cipher.getInstance("AES/GCM/NoPadding")
        aes.init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKey, "AES"), GCMParameterSpec(128, iv))
        aes.updateAAD(BugReportPayloadBuilder.ENVELOPE_AAD.toByteArray(Charsets.UTF_8))
        val gz = aes.doFinal(ct)
        val recovered = GZIPInputStream(ByteArrayInputStream(gz)).bufferedReader(Charsets.UTF_8).readText()
        assertEquals(json, recovered)
    }

    @Test
    fun webViewDiagnostics_tagHelperAndRingBufferWorkWithoutLeakingTokens() {
        BugReportManager.clearWebViewEventsForTest()
        assertEquals(240, BugReportPayloadBuilder.MAX_LOG_LINES)
        assertEquals(
            "localhost:4400/#tok",
            BugReportManager.safeResourceTag("http://localhost:4400/#t=super_secret_token_123")
        )
        assertEquals(
            "loopback:4400/main.js",
            BugReportManager.safeResourceTag("http://127.0.0.1:4400/main.js?v=fe6c0217")
        )
        assertEquals(
            "ext:-1/foo",
            BugReportManager.safeResourceTag("https://evil.example.com/foo?token=abc")
        )
        assertFalse(BugReportManager.safeResourceTag("http://localhost:4400/#t=secret").contains("secret"))

        BugReportManager.recordWebViewEvent("JS_ERR", "Uncaught ReferenceError: boom")
        BugReportManager.recordDomProbe("t+2s", "\"{\\\"rootLen\\\":0,\\\"errs\\\":1}\"")
        val events = BugReportManager.snapshotWebViewEvents()
        assertEquals(2, events.size)
        assertTrue(events[0].contains("[JS_ERR]"))
        assertTrue(events[1].contains("rootLen"))
        assertTrue(BugReportManager.WEBVIEW_DIAG_JS.contains("unhandledrejection"))
        assertTrue(BugReportManager.DOM_PROBE_JS.contains("main.js"))
    }
}
