package com.termux.app

/**
 * Redacts email addresses, OAuth/API tokens, bearer credentials, and Hub URL tokens
 * from diagnostic logs before copying or sharing.
 */
object AntigravityLogRedactor {

    private val URL_TOKEN_REGEX = Regex(
        """([#?&](?:t|token|access_token|refresh_token|id_token|code|secret|key|api_key)=)[^&\s"'<>]+""",
        RegexOption.IGNORE_CASE
    )
    private val AUTH_HEADER_REGEX = Regex(
        """((?:authorization\s*[:=]\s*(?:bearer\s+)?)|(?:\bbearer\s+)|(?:x-(?:goog-)?api-key\s*[:=]\s*)|(?:GEMINI_API_KEY\s*=\s*))[A-Za-z0-9._~+/=-]{8,}""",
        RegexOption.IGNORE_CASE
    )
    private val V2RAY_URI_REGEX = Regex(
        """\b(?:vless|vmess|trojan|ss)://[^\s"'<>]+""",
        RegexOption.IGNORE_CASE
    )
    private val JSON_SECRET_REGEX = Regex(
        """("(?:access_token|refresh_token|id_token|bridge_token|token|client_secret|api_key|secret|password|privateKey|publicKey|shortId)"\s*:\s*")[^"]+(")""",
        RegexOption.IGNORE_CASE
    )
    private val JSON_UUID_ID_REGEX = Regex(
        """("id"\s*:\s*")[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}(")"""
    )
    private val KNOWN_TOKEN_REGEX = Regex(
        """\b(?:ya29\.[A-Za-z0-9._-]+|AIza[0-9A-Za-z_-]{20,}|gh[pousr]_[A-Za-z0-9_]{20,}|sk-[A-Za-z0-9_-]{20,}|gsk_[A-Za-z0-9_-]{20,}|xai-[A-Za-z0-9_-]{20,}|eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,})\b"""
    )
    private val EMAIL_REGEX = Regex(
        """\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b"""
    )

    fun redact(raw: String): String {
        if (raw.isEmpty()) return raw
        return raw
            .replace(V2RAY_URI_REGEX, "[REDACTED_PROXY_URI]")
            .replace(URL_TOKEN_REGEX, "$1[REDACTED]")
            .replace(AUTH_HEADER_REGEX, "$1[REDACTED]")
            .replace(JSON_SECRET_REGEX, "$1[REDACTED]$2")
            .replace(JSON_UUID_ID_REGEX, "$1[REDACTED]$2")
            .replace(KNOWN_TOKEN_REGEX, "[REDACTED_TOKEN]")
            .replace(EMAIL_REGEX, "[REDACTED_EMAIL]")
    }
}
