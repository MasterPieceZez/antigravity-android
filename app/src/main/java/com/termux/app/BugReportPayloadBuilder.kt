package com.termux.app

import android.os.Build
import android.util.Base64
import com.termux.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLException

/**
 * Single auditable builder for opt-in encrypted bug reports.
 *
 * Strictly collects only app/device compatibility metadata, error context,
 * and redacted log lines — never emails, tokens, proxy configs, subscription URLs,
 * terminal history, project files, device IDs, or client IPs.
 */
object BugReportPayloadBuilder {

    const val SCHEMA_VERSION = 1
    const val REPORT_ENDPOINT = "https://bugs.plazix.xyz/v1/report"
    const val ENVELOPE_ALG = "RSA-OAEP-256+A256GCM"
    const val ENVELOPE_AAD = "agy-bug-report-v1"
    const val MAX_LOG_LINES = 160
    const val MAX_ENVELOPE_BYTES = 64 * 1024

    // RSA-2048 SPKI public key (DER, Base64). Only the server holds the private key.
    const val PUBLIC_KEY_DER_B64 =
        "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAyxk+Y3m+yXziyy8ZJWk9Kpyn23HudW6foGoUSvx5XK367/j9WSfWH0ljd65C/4PfjBqN1+8b3TISlpgbnFipWqWx8VLZmOomJPkgamwzGPQGd0W9NLhXYqMPoifQJTRrM/ckgdW9sswavf9BLS0Xl40JK4meFsCie3ely49wYm7hX49raRKRhwGTwqlbiKw60ALWwNco5u1qQLmo13APOVd9TMZXp4rqYT7RDOgfo5FoPb0BG7jPDwbwtqVsuoaQV5Nq1MpwmqmUf0tQA0RJEKxwdrTYew3l+hQ/phM2x0ghDf6zajeTJ7edwMKWcE29kIANCdLiOr9BaZU12UqbbQIDAQAB"

    private val ALLOWED_CATEGORIES = setOf("crash", "proxy", "backup", "bridge", "updater", "cipher", "hub", "manual")

    private val GENERIC_URL_REGEX = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val IPV4_REGEX = Regex("""\b(?:\d{1,3}\.){3}\d{1,3}\b""")
    private val COOKIE_HEADER_REGEX = Regex("""(?i)\b(?:cookie|set-cookie|x-api-key)\s*[:=]\s*[^\r\n;]+""")
    private val HOME_PATH_REGEX = Regex("""/data/(?:user/\d+|data)/[A-Za-z0-9._-]+/files""")
    private val USER_EMAIL_HINT_REGEX = Regex("""\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b""")
    private val NOISE_MSG_PATTERNS = listOf(
        "no space left",
        "enospc",
        "permission denied",
        "malformed",
        "unsupported scheme",
        "invalid url",
        "invalid proxy",
        "no supported v2ray",
        "failed to parse any config",
        "no proxy profile configured",
        "xray-core is not installed",
        "subscription url must start",
        "user cancelled",
        "canceled"
    )

    private val secureRandom = SecureRandom()

    data class ReportInput(
        val category: String,
        val errorClass: String,
        val message: String,
        val stackTrace: String = "",
        val logs: List<String> = emptyList(),
        val userNote: String = "",
        val appVersion: String = BuildConfig.VERSION_NAME,
        val appCode: Int = BuildConfig.VERSION_CODE,
        val appVariant: String = if (BuildConfig.AGY_LITE_UPDATE) "lite" else "standalone",
        val appLocale: String = Locale.getDefault().language.ifBlank { "en" },
        val sdk: Int = Build.VERSION.SDK_INT,
        val release: String = Build.VERSION.RELEASE.orEmpty(),
        val abi: String = Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
        val manufacturer: String = Build.MANUFACTURER.orEmpty(),
        val model: String = Build.MODEL.orEmpty(),
        val webViewVersion: String = "",
        val proxyEnabled: Boolean = false,
        val xrayInstalled: Boolean = false,
        val xrayVersion: String = "",
        val hubRunning: Boolean = false,
        val reportId: String = UUID.randomUUID().toString(),
        val timestampUtc: String = currentMinuteUtc()
    )

    /**
     * Deep redaction applied to error messages, stack traces, AND log lines.
     */
    fun redactDeep(raw: String): String {
        if (raw.isEmpty()) return ""
        return AntigravityLogRedactor.redact(raw)
            .replace(COOKIE_HEADER_REGEX, "[REDACTED_HEADER]")
            .replace(GENERIC_URL_REGEX, "[REDACTED_URL]")
            .replace(IPV4_REGEX, "[REDACTED_IP]")
            .replace(USER_EMAIL_HINT_REGEX, "[REDACTED_EMAIL]")
            .replace(HOME_PATH_REGEX, "<app_files>")
    }

    /**
     * Filters out expected user/network/device-limit conditions so only genuine
     * app failures are surfaced as bug candidates.
     */
    fun isLikelyNoise(category: String, throwable: Throwable?, message: String): Boolean {
        if (category.equals("crash", ignoreCase = true) || category.equals("manual", ignoreCase = true)) {
            return false
        }
        var cur: Throwable? = throwable
        var depth = 0
        while (cur != null && depth < 6) {
            if (cur is kotlinx.coroutines.CancellationException) return true
            if (cur is UnknownHostException ||
                cur is ConnectException ||
                cur is SocketTimeoutException ||
                cur is NoRouteToHostException ||
                cur is SocketException ||
                cur is InterruptedIOException ||
                cur is SSLException
            ) {
                return true
            }
            if (cur is IllegalArgumentException && (category == "proxy" || category == "backup")) {
                return true
            }
            cur = cur.cause
            depth++
        }
        val lower = message.lowercase(Locale.US)
        if (NOISE_MSG_PATTERNS.any { lower.contains(it) }) return true
        return false
    }

    /**
     * Stable fingerprint grouping the same bug across devices & users.
     */
    fun computeFingerprint(category: String, errorClass: String, stackTrace: String): String {
        val topAppFrame = stackTrace.lineSequence()
            .map { it.trim() }
            .firstOrNull {
                it.startsWith("at com.termux.app.") || it.startsWith("at com.agy.")
            }
            .orEmpty()
        val norm = "${category.lowercase(Locale.US)}|${errorClass.trim()}|${topAppFrame.take(160)}"
        val digest = MessageDigest.getInstance("SHA-256").digest(norm.toByteArray(Charsets.UTF_8))
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }

    fun normalizeCategory(raw: String): String {
        val c = raw.trim().lowercase(Locale.US)
        return if (c in ALLOWED_CATEGORIES) c else "manual"
    }

    fun currentMinuteUtc(nowMs: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:00'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(nowMs))
    }

    fun buildPayloadJson(
        input: ReportInput,
        includeDeviceModel: Boolean = true,
        includeLogs: Boolean = true,
        userNoteOverride: String? = null
    ): JSONObject {
        val category = normalizeCategory(input.category)
        val cleanClass = input.errorClass.trim().take(160)
        val cleanMsg = redactDeep(input.message).take(1000)
        val cleanTrace = redactDeep(input.stackTrace).take(18000)
        val fingerprint = computeFingerprint(category, cleanClass, cleanTrace)

        val logArray = JSONArray()
        if (includeLogs) {
            for (line in input.logs.takeLast(MAX_LOG_LINES)) {
                val redacted = redactDeep(line).take(600)
                if (redacted.isNotBlank()) logArray.put(redacted)
            }
        }

        val note = redactDeep((userNoteOverride ?: input.userNote).trim()).take(1000)

        return JSONObject().apply {
            put("schema_version", SCHEMA_VERSION)
            put("report_id", input.reportId)
            put("timestamp", input.timestampUtc)
            put("app", JSONObject().apply {
                put("version", input.appVersion.take(40))
                put("code", input.appCode)
                put("variant", input.appVariant.take(24))
                put("locale", input.appLocale.take(16))
            })
            put("device", JSONObject().apply {
                put("sdk", input.sdk)
                put("release", input.release.take(24))
                put("abi", input.abi.take(24))
                put("manufacturer", if (includeDeviceModel) input.manufacturer.take(48) else "omitted")
                put("model", if (includeDeviceModel) input.model.take(64) else "omitted")
                put("webview", input.webViewVersion.take(48))
            })
            put("state", JSONObject().apply {
                put("proxy_enabled", input.proxyEnabled)
                put("xray_installed", input.xrayInstalled)
                put("xray_version", input.xrayVersion.take(40))
                put("hub_running", input.hubRunning)
            })
            put("error", JSONObject().apply {
                put("category", category)
                put("class", cleanClass)
                put("message", cleanMsg)
                put("stacktrace", cleanTrace)
                put("fingerprint", fingerprint)
            })
            put("logs", logArray)
            put("user_note", note)
        }
    }

    /**
     * Compresses JSON with gzip and encrypts it into an RSA-OAEP-256 + AES-256-GCM envelope.
     */
    fun encryptEnvelope(jsonString: String, pubKeyDerB64: String = PUBLIC_KEY_DER_B64): String {
        val gzOut = ByteArrayOutputStream()
        GZIPOutputStream(gzOut).use { gz ->
            gz.write(jsonString.toByteArray(Charsets.UTF_8))
        }
        val gzBytes = gzOut.toByteArray()

        val aesKey = ByteArray(32).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }

        val aesCipher = Cipher.getInstance("AES/GCM/NoPadding")
        aesCipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"), GCMParameterSpec(128, iv))
        aesCipher.updateAAD(ENVELOPE_AAD.toByteArray(Charsets.UTF_8))
        val ct = aesCipher.doFinal(gzBytes)

        val pubKeyBytes = Base64.decode(pubKeyDerB64, Base64.DEFAULT)
        val pubKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(pubKeyBytes))
        val rsaCipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
        rsaCipher.init(
            Cipher.ENCRYPT_MODE,
            pubKey,
            OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT)
        )
        val ek = rsaCipher.doFinal(aesKey)

        val env = JSONObject().apply {
            put("v", 1)
            put("alg", ENVELOPE_ALG)
            put("ek", Base64.encodeToString(ek, Base64.NO_WRAP))
            put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            put("ct", Base64.encodeToString(ct, Base64.NO_WRAP))
        }
        val encoded = env.toString()
        require(encoded.toByteArray(Charsets.UTF_8).size <= MAX_ENVELOPE_BYTES) {
            "Encrypted report exceeds 64 KB cap"
        }
        return encoded
    }
}
