package com.termux.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URLDecoder
import java.util.Locale

data class ProxyProfile(
    val id: String,
    val name: String,
    val protocol: String,
    val rawConfig: String,
    val server: String,
    val port: Int,
    val lastLatencyMs: Long = -1L,
    val addedAt: Long = 0L
)

data class ProxyRoutingScope(
    val hubEnabled: Boolean = true,
    val downloadsEnabled: Boolean = true,
    val webViewEnabled: Boolean = true,
    val terminalEnabled: Boolean = false
) {
    fun summaryCount(): Int {
        var c = 0
        if (hubEnabled) c++
        if (downloadsEnabled) c++
        if (webViewEnabled) c++
        if (terminalEnabled) c++
        return c
    }
}

data class ParsedProxyConfig(
    val protocol: String,
    val name: String,
    val server: String,
    val port: Int,
    val outboundJson: JSONObject
)

/**
 * Pure-Kotlin V2Ray/Xray share-link parser, subscription decoder, config generator,
 * and helper utilities for in-app local proxy routing (no VpnService).
 */
object V2RayConfigBuilder {

    const val DEFAULT_SOCKS_PORT = 20808
    const val DEFAULT_HTTP_PORT = 20809
    const val FALLBACK_XRAY_VERSION = "v26.11.9"

    const val NO_PROXY_LIST =
        "localhost,127.0.0.1,::1,.local,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16"

    private val DGST_SHA256_REGEX = Regex(
        """^SHA2-256\s*=\s*([0-9a-fA-F]{64})\s*$""",
        RegexOption.MULTILINE
    )

    private val SUPPORTED_SCHEMES = listOf("vless://", "vmess://", "trojan://", "ss://")

    fun selectXrayAssetName(supportedAbis: Array<String>): String? {
        for (abi in supportedAbis) {
            when (abi.lowercase(Locale.US)) {
                "arm64-v8a", "aarch64" -> return "Xray-android-arm64-v8a.zip"
                "x86_64", "amd64" -> return "Xray-android-amd64.zip"
            }
        }
        return null
    }

    fun parseDgstSha256(dgstText: String): String? {
        val match = DGST_SHA256_REGEX.find(dgstText) ?: return null
        return match.groupValues[1].lowercase(Locale.US)
    }

    fun buildProxyEnvVars(
        httpPort: Int = DEFAULT_HTTP_PORT,
        socksPort: Int = DEFAULT_SOCKS_PORT
    ): Map<String, String> {
        val httpUrl = "http://127.0.0.1:$httpPort"
        val socksUrl = "socks5h://127.0.0.1:$socksPort"
        return linkedMapOf(
            "HTTP_PROXY" to httpUrl,
            "HTTPS_PROXY" to httpUrl,
            "http_proxy" to httpUrl,
            "https_proxy" to httpUrl,
            "ALL_PROXY" to socksUrl,
            "all_proxy" to socksUrl,
            "NO_PROXY" to NO_PROXY_LIST,
            "no_proxy" to NO_PROXY_LIST
        )
    }

    val PROXY_ENV_KEYS: List<String> = listOf(
        "HTTP_PROXY", "HTTPS_PROXY", "http_proxy", "https_proxy",
        "ALL_PROXY", "all_proxy", "NO_PROXY", "no_proxy"
    )

    fun parseShareLinkOrJson(raw: String): Result<ParsedProxyConfig> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty proxy configuration"))
        }
        return runCatching {
            val lower = trimmed.lowercase(Locale.US)
            when {
                lower.startsWith("vless://") -> parseVless(trimmed)
                lower.startsWith("vmess://") -> parseVmess(trimmed)
                lower.startsWith("trojan://") -> parseTrojan(trimmed)
                lower.startsWith("ss://") -> parseShadowsocks(trimmed)
                trimmed.startsWith("{") -> parseRawJson(trimmed)
                else -> throw IllegalArgumentException(
                    "Unsupported format. Paste vless://, vmess://, trojan://, ss://, or Xray JSON."
                )
            }
        }
    }

    fun buildFullXrayConfigJson(
        rawConfig: String,
        socksPort: Int = DEFAULT_SOCKS_PORT,
        httpPort: Int = DEFAULT_HTTP_PORT
    ): Result<String> {
        val trimmed = rawConfig.trim()
        return runCatching {
            val inbounds = buildLocalInbounds(socksPort, httpPort)
            if (trimmed.startsWith("{")) {
                val root = JSONObject(trimmed)
                val outbounds = root.optJSONArray("outbounds")
                    ?: throw IllegalArgumentException("Xray JSON is missing 'outbounds'")
                if (outbounds.length() == 0) {
                    throw IllegalArgumentException("Xray JSON 'outbounds' is empty")
                }
                root.put("inbounds", inbounds)
                if (!root.has("log")) {
                    root.put("log", JSONObject().put("loglevel", "warning"))
                }
                ensurePrivateBypassRouting(root)
                return@runCatching root.toString(2)
            }

            val parsed = parseShareLinkOrJson(trimmed).getOrThrow()
            val outbounds = JSONArray().apply {
                put(parsed.outboundJson)
                put(
                    JSONObject()
                        .put("tag", "direct")
                        .put("protocol", "freedom")
                        .put("settings", JSONObject())
                )
            }
            val root = JSONObject()
                .put("log", JSONObject().put("loglevel", "warning"))
                .put("dns", buildDefaultDnsObject())
                .put("inbounds", inbounds)
                .put("outbounds", outbounds)
            ensurePrivateBypassRouting(root)
            root.toString(2)
        }
    }

    fun parseSubscriptionBody(body: String): List<String> {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return emptyList()
        val decoded = if (containsSupportedUri(trimmed)) {
            trimmed
        } else {
            runCatching { decodeBase64Flexible(trimmed) }.getOrDefault(trimmed)
        }
        return decoded.lineSequence()
            .map { it.trim() }
            .filter { line -> SUPPORTED_SCHEMES.any { line.lowercase(Locale.US).startsWith(it) } }
            .distinct()
            .toList()
    }

    private fun containsSupportedUri(text: String): Boolean {
        val lower = text.lowercase(Locale.US)
        return SUPPORTED_SCHEMES.any { lower.contains(it) }
    }

    private fun buildDefaultDnsObject(): JSONObject = JSONObject()
        .put(
            "servers",
            JSONArray()
                .put("https://1.1.1.1/dns-query")
                .put("https://8.8.8.8/dns-query")
                .put("localhost")
        )
        .put("queryStrategy", "UseIPv4")

    private fun buildSniffingObject(): JSONObject = JSONObject()
        .put("enabled", true)
        .put("destOverride", JSONArray().put("http").put("tls").put("quic"))
        .put("routeOnly", true)

    private fun buildLocalInbounds(socksPort: Int, httpPort: Int): JSONArray {
        val socks = JSONObject()
            .put("tag", "local-socks")
            .put("listen", "127.0.0.1")
            .put("port", socksPort)
            .put("protocol", "socks")
            .put(
                "settings",
                JSONObject()
                    .put("auth", "noauth")
                    .put("udp", true)
            )
            .put("sniffing", buildSniffingObject())
        val http = JSONObject()
            .put("tag", "local-http")
            .put("listen", "127.0.0.1")
            .put("port", httpPort)
            .put("protocol", "http")
            .put("settings", JSONObject())
            .put("sniffing", buildSniffingObject())
        return JSONArray().put(socks).put(http)
    }

    private fun ensurePrivateBypassRouting(root: JSONObject) {
        val outbounds = root.optJSONArray("outbounds")
        var directTag = "direct"
        if (outbounds != null) {
            var foundDirect: String? = null
            for (i in 0 until outbounds.length()) {
                val obj = outbounds.optJSONObject(i) ?: continue
                val tag = obj.optString("tag")
                if (tag == "direct") {
                    foundDirect = "direct"
                    break
                }
                if (foundDirect == null && obj.optString("protocol").equals("freedom", ignoreCase = true) && tag.isNotBlank()) {
                    foundDirect = tag
                }
            }
            if (foundDirect != null) {
                directTag = foundDirect
            } else {
                outbounds.put(
                    JSONObject()
                        .put("tag", "direct")
                        .put("protocol", "freedom")
                        .put("settings", JSONObject())
                )
            }
            for (i in 0 until outbounds.length()) {
                outbounds.optJSONObject(i)?.let { flattenLegacyOutbound(it) }
            }
        }
        if (root.has("routing")) {
            val routing = root.optJSONObject("routing") ?: return
            val existingRules = routing.optJSONArray("rules") ?: JSONArray()
            val loopbackRule = JSONObject()
                .put("type", "field")
                .put("ip", JSONArray().put("127.0.0.0/8").put("::1/128"))
                .put("outboundTag", directTag)
            val merged = JSONArray().put(loopbackRule)
            for (i in 0 until existingRules.length()) {
                merged.put(existingRules.get(i))
            }
            routing.put("rules", merged)
            return
        }
        val privateIps = JSONArray()
            .put("127.0.0.0/8")
            .put("::1/128")
            .put("10.0.0.0/8")
            .put("172.16.0.0/12")
            .put("192.168.0.0/16")
        val rule = JSONObject()
            .put("type", "field")
            .put("ip", privateIps)
            .put("outboundTag", directTag)
        root.put(
            "routing",
            JSONObject()
                .put("domainStrategy", "AsIs")
                .put("rules", JSONArray().put(rule))
        )
    }

    private fun parseRawJson(raw: String): ParsedProxyConfig {
        val root = JSONObject(raw)
        val outbounds = root.optJSONArray("outbounds")
            ?: throw IllegalArgumentException("Xray JSON is missing 'outbounds'")
        if (outbounds.length() == 0) {
            throw IllegalArgumentException("Xray JSON 'outbounds' is empty")
        }
        val first = outbounds.optJSONObject(0)
            ?: throw IllegalArgumentException("Invalid outbound object in Xray JSON")
        val protocol = first.optString("protocol", "json").ifBlank { "json" }.lowercase(Locale.US)
        val (server, port) = extractServerPortFromOutbound(first)
        val remarks = root.optString("remarks").trim().ifBlank { "$protocol ($server:$port)" }
        return ParsedProxyConfig(
            protocol = protocol,
            name = remarks,
            server = server,
            port = port,
            outboundJson = first
        )
    }

    private fun flattenLegacyOutbound(outbound: JSONObject) {
        val protocol = outbound.optString("protocol").lowercase(Locale.US)
        val settings = outbound.optJSONObject("settings") ?: return
        when (protocol) {
            "vless", "vmess" -> {
                val vnext = settings.optJSONArray("vnext")?.optJSONObject(0) ?: return
                val flat = JSONObject()
                vnext.optString("address").takeIf { it.isNotBlank() }?.let { flat.put("address", it) }
                vnext.optInt("port", 0).takeIf { it > 0 }?.let { flat.put("port", it) }
                val user = vnext.optJSONArray("users")?.optJSONObject(0)
                if (user != null) {
                    val keys = user.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        flat.put(k, user.get(k))
                    }
                }
                outbound.put("settings", flat)
            }
            "trojan", "shadowsocks" -> {
                val srv = settings.optJSONArray("servers")?.optJSONObject(0) ?: return
                val flat = JSONObject()
                val keys = srv.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    flat.put(k, srv.get(k))
                }
                outbound.put("settings", flat)
            }
        }
    }

    private fun extractServerPortFromOutbound(outbound: JSONObject): Pair<String, Int> {
        val settings = outbound.optJSONObject("settings") ?: return "custom" to 0
        val flatAddr = settings.optString("address")
        if (flatAddr.isNotBlank()) {
            return flatAddr to settings.optInt("port", 0)
        }
        val vnext = settings.optJSONArray("vnext")?.optJSONObject(0)
        if (vnext != null) {
            return vnext.optString("address", "custom") to vnext.optInt("port", 0)
        }
        val srv = settings.optJSONArray("servers")?.optJSONObject(0)
        if (srv != null) {
            return srv.optString("address", "custom") to srv.optInt("port", 0)
        }
        return "custom" to 0
    }

    private fun parseVless(raw: String): ParsedProxyConfig {
        val rawMain = raw.substringBefore("#")
        val rawFragment = raw.substringAfter("#", "")
        val uri = URI(rawMain)
        val uuid = uri.rawUserInfo?.let { urlDecode(it) }?.trim().orEmpty()
        require(uuid.isNotEmpty()) { "VLESS URI is missing UUID" }
        val host = uri.host?.trim()?.removePrefix("[")?.removeSuffix("]").orEmpty()
        require(host.isNotEmpty()) { "VLESS URI is missing server host" }
        val port = if (uri.port > 0) uri.port else 443
        val params = parseQueryParams(uri.rawQuery)
        val name = rawFragment.takeIf { it.isNotEmpty() }?.let { urlDecode(it).trim() }
            ?.takeIf { it.isNotEmpty() } ?: "VLESS $host:$port"

        val encryption = params["encryption"].orEmpty().ifBlank { "none" }
        val flow = params["flow"].orEmpty().trim()
        val settings = JSONObject()
            .put("address", host)
            .put("port", port)
            .put("id", uuid)
            .put("encryption", encryption)
        if (flow.isNotEmpty()) {
            settings.put("flow", flow)
        }

        val stream = buildStreamSettings(params, defaultSecurity = "none")
        val outbound = JSONObject()
            .put("tag", "proxy")
            .put("protocol", "vless")
            .put("settings", settings)
            .put("streamSettings", stream)

        return ParsedProxyConfig("vless", name, host, port, outbound)
    }

    private fun parseVmess(raw: String): ParsedProxyConfig {
        val payload = raw.substringAfter("://").substringBefore("#").trim()
        val json = JSONObject(decodeBase64Flexible(payload))
        val host = json.optString("add").trim()
        require(host.isNotEmpty()) { "VMess config is missing server address" }
        val port = when (val p = json.opt("port")) {
            is Number -> p.toInt()
            is String -> p.trim().toIntOrNull() ?: 443
            else -> 443
        }
        val uuid = json.optString("id").trim()
        require(uuid.isNotEmpty()) { "VMess config is missing UUID" }
        val alterId = when (val aid = json.opt("aid")) {
            is Number -> aid.toInt()
            is String -> aid.trim().toIntOrNull() ?: 0
            else -> 0
        }
        val security = json.optString("scy", "auto").ifBlank { "auto" }
        val name = json.optString("ps").trim().ifBlank { "VMess $host:$port" }

        val settings = JSONObject()
            .put("address", host)
            .put("port", port)
            .put("id", uuid)
            .put("alterId", alterId)
            .put("security", security)

        val params = linkedMapOf<String, String>()
        val net = json.optString("net", "tcp").ifBlank { "tcp" }
        params["type"] = net
        val tls = json.optString("tls", "").trim()
        if (tls.isNotEmpty()) params["security"] = tls
        val sni = json.optString("sni", "").trim()
        if (sni.isNotEmpty()) params["sni"] = sni
        val hostHdr = json.optString("host", "").trim()
        if (hostHdr.isNotEmpty()) params["host"] = hostHdr
        val path = json.optString("path", "").trim()
        if (path.isNotEmpty()) {
            if (net.equals("grpc", ignoreCase = true)) {
                params["serviceName"] = path
            } else {
                params["path"] = path
            }
        }
        val alpn = json.optString("alpn", "").trim()
        if (alpn.isNotEmpty()) params["alpn"] = alpn
        val fp = json.optString("fp", "").trim()
        if (fp.isNotEmpty()) params["fp"] = fp

        val outbound = JSONObject()
            .put("tag", "proxy")
            .put("protocol", "vmess")
            .put("settings", settings)
            .put("streamSettings", buildStreamSettings(params, defaultSecurity = "none"))

        return ParsedProxyConfig("vmess", name, host, port, outbound)
    }

    private fun parseTrojan(raw: String): ParsedProxyConfig {
        val rawMain = raw.substringBefore("#")
        val rawFragment = raw.substringAfter("#", "")
        val uri = URI(rawMain)
        val password = uri.rawUserInfo?.let { urlDecode(it) }?.trim().orEmpty()
        require(password.isNotEmpty()) { "Trojan URI is missing password" }
        val host = uri.host?.trim()?.removePrefix("[")?.removeSuffix("]").orEmpty()
        require(host.isNotEmpty()) { "Trojan URI is missing server host" }
        val port = if (uri.port > 0) uri.port else 443
        val params = parseQueryParams(uri.rawQuery)
        val name = rawFragment.takeIf { it.isNotEmpty() }?.let { urlDecode(it).trim() }
            ?.takeIf { it.isNotEmpty() } ?: "Trojan $host:$port"

        val settings = JSONObject()
            .put("address", host)
            .put("port", port)
            .put("password", password)

        val outbound = JSONObject()
            .put("tag", "proxy")
            .put("protocol", "trojan")
            .put("settings", settings)
            .put("streamSettings", buildStreamSettings(params, defaultSecurity = "tls"))

        return ParsedProxyConfig("trojan", name, host, port, outbound)
    }

    private fun parseShadowsocks(raw: String): ParsedProxyConfig {
        val withoutScheme = raw.substringAfter("://")
        val fragmentPart = withoutScheme.substringAfter("#", "")
        val mainPart = withoutScheme.substringBefore("#")

        val method: String
        val password: String
        val host: String
        val port: Int

        val beforeQuery = mainPart.substringBefore("?")
        val atIdx = beforeQuery.lastIndexOf('@')
        if (atIdx > 0) {
            // SIP002: base64(method:password)@host:port (or plaintext user:pass@host:port)
            val userPart = beforeQuery.substring(0, atIdx)
            val hostPortPart = beforeQuery.substring(atIdx + 1)
            val decodedUser = if (userPart.contains(":")) {
                urlDecode(userPart)
            } else {
                decodeBase64Flexible(userPart)
            }
            val colonIdx = decodedUser.indexOf(':')
            require(colonIdx > 0) { "Invalid Shadowsocks credentials" }
            method = decodedUser.substring(0, colonIdx).trim()
            password = decodedUser.substring(colonIdx + 1)
            val hp = parseHostPort(hostPortPart)
            host = hp.first
            port = hp.second
        } else {
            // Legacy: base64(method:password@host:port)
            val decoded = decodeBase64Flexible(mainPart)
            val atIdx = decoded.lastIndexOf('@')
            require(atIdx > 0) { "Invalid Shadowsocks URI" }
            val creds = decoded.substring(0, atIdx)
            val hostPortPart = decoded.substring(atIdx + 1)
            val colonIdx = creds.indexOf(':')
            require(colonIdx > 0) { "Invalid Shadowsocks credentials" }
            method = creds.substring(0, colonIdx).trim()
            password = creds.substring(colonIdx + 1)
            val hp = parseHostPort(hostPortPart)
            host = hp.first
            port = hp.second
        }

        require(host.isNotEmpty() && port in 1..65535) { "Invalid Shadowsocks server or port" }
        val name = fragmentPart.takeIf { it.isNotEmpty() }?.let { urlDecode(it).trim() }
            ?.takeIf { it.isNotEmpty() } ?: "SS $host:$port"

        val settings = JSONObject()
            .put("address", host)
            .put("port", port)
            .put("method", method)
            .put("password", password)

        val outbound = JSONObject()
            .put("tag", "proxy")
            .put("protocol", "shadowsocks")
            .put("settings", settings)

        return ParsedProxyConfig("ss", name, host, port, outbound)
    }

    private fun parseHostPort(hostPort: String): Pair<String, Int> {
        val clean = hostPort.trim().trimEnd('/')
        return if (clean.startsWith("[")) {
            val end = clean.indexOf(']')
            require(end > 1) { "Invalid IPv6 host" }
            val host = clean.substring(1, end)
            val port = clean.substring(end + 1).removePrefix(":").toIntOrNull()
                ?: throw IllegalArgumentException("Invalid port")
            host to port
        } else {
            val colon = clean.lastIndexOf(':')
            require(colon > 0) { "Missing port in server address" }
            val host = clean.substring(0, colon)
            val port = clean.substring(colon + 1).toIntOrNull()
                ?: throw IllegalArgumentException("Invalid port")
            host to port
        }
    }

    private fun buildStreamSettings(
        params: Map<String, String>,
        defaultSecurity: String
    ): JSONObject {
        val network = params["type"]?.lowercase(Locale.US)?.ifBlank { "tcp" } ?: "tcp"
        val security = params["security"]?.lowercase(Locale.US)?.ifBlank { defaultSecurity }
            ?: defaultSecurity
        val stream = JSONObject()
            .put("network", network)
            .put("security", security)

        val sni = params["sni"]?.takeIf { it.isNotBlank() }
            ?: params["peer"]?.takeIf { it.isNotBlank() }
        val fp = params["fp"]?.takeIf { it.isNotBlank() }
        val alpnRaw = params["alpn"]?.takeIf { it.isNotBlank() }
        val allowInsecure = params["allowInsecure"]?.let { it == "1" || it.equals("true", true) }
            ?: false

        when (security) {
            "tls" -> {
                val tls = JSONObject()
                if (sni != null) tls.put("serverName", sni)
                if (fp != null) tls.put("fingerprint", fp)
                if (alpnRaw != null) {
                    val arr = JSONArray()
                    alpnRaw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { arr.put(it) }
                    if (arr.length() > 0) tls.put("alpn", arr)
                }
                if (allowInsecure) tls.put("allowInsecure", true)
                stream.put("tlsSettings", tls)
            }
            "reality" -> {
                val reality = JSONObject()
                if (sni != null) reality.put("serverName", sni)
                reality.put("fingerprint", fp ?: "chrome")
                params["pbk"]?.takeIf { it.isNotBlank() }?.let { reality.put("publicKey", it) }
                params["sid"]?.let { reality.put("shortId", it) }
                params["spx"]?.takeIf { it.isNotBlank() }?.let { reality.put("spiderX", it) }
                params["pqv"]?.takeIf { it.isNotBlank() }?.let { reality.put("mldsa65Verify", it) }
                stream.put("realitySettings", reality)
            }
        }

        val hostHdr = params["host"]?.takeIf { it.isNotBlank() }
        val path = params["path"]?.takeIf { it.isNotBlank() } ?: "/"
        when (network) {
            "tcp", "raw" -> {
                if (params["headerType"].equals("http", ignoreCase = true)) {
                    val req = JSONObject()
                        .put("path", JSONArray().put(path))
                    if (hostHdr != null) {
                        val hosts = JSONArray()
                        hostHdr.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { hosts.put(it) }
                        if (hosts.length() > 0) {
                            req.put("headers", JSONObject().put("Host", hosts))
                        }
                    }
                    val header = JSONObject()
                        .put("type", "http")
                        .put("request", req)
                    val tcpKey = if (network == "raw") "rawSettings" else "tcpSettings"
                    stream.put(tcpKey, JSONObject().put("header", header))
                }
            }
            "ws" -> {
                val ws = JSONObject().put("path", path)
                if (hostHdr != null) {
                    ws.put("host", hostHdr)
                }
                stream.put("wsSettings", ws)
            }
            "grpc" -> {
                val serviceName = params["serviceName"]?.takeIf { it.isNotBlank() }
                    ?: params["path"]?.takeIf { it.isNotBlank() }
                    ?: ""
                val grpc = JSONObject().put("serviceName", serviceName)
                params["authority"]?.takeIf { it.isNotBlank() }?.let { grpc.put("authority", it) }
                if (params["mode"].equals("multi", ignoreCase = true)) {
                    grpc.put("multiMode", true)
                }
                stream.put("grpcSettings", grpc)
            }
            "httpupgrade" -> {
                val hu = JSONObject().put("path", path)
                if (hostHdr != null) hu.put("host", hostHdr)
                stream.put("httpupgradeSettings", hu)
            }
            "xhttp", "splithttp" -> {
                val xh = JSONObject().put("path", path)
                if (hostHdr != null) xh.put("host", hostHdr)
                params["mode"]?.takeIf { it.isNotBlank() }?.let { xh.put("mode", it) }
                params["extra"]?.takeIf { it.isNotBlank() }?.let { extraRaw ->
                    runCatching { JSONObject(extraRaw) }.getOrNull()?.let { xh.put("extra", it) }
                }
                stream.put("xhttpSettings", xh)
            }
            "http", "h2" -> {
                val http = JSONObject().put("path", path)
                if (hostHdr != null) {
                    val hosts = JSONArray()
                    hostHdr.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { hosts.put(it) }
                    if (hosts.length() > 0) http.put("host", hosts)
                }
                stream.put("httpSettings", http)
            }
        }
        return stream
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val map = linkedMapOf<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val idx = pair.indexOf('=')
            val key = if (idx >= 0) urlDecode(pair.substring(0, idx)) else urlDecode(pair)
            val value = if (idx >= 0) urlDecode(pair.substring(idx + 1)) else ""
            if (key.isNotEmpty()) map[key] = value
        }
        return map
    }

    private fun urlDecode(value: String): String {
        return runCatching {
            URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")
        }.getOrDefault(value)
    }

    private fun decodeBase64Flexible(input: String): String {
        val cleaned = input.trim().replace("\n", "").replace("\r", "").replace(" ", "")
            .trimEnd('=')
        if (cleaned.isEmpty()) return ""
        val out = ByteArray((cleaned.length * 3) / 4)
        var outPos = 0
        var buf = 0
        var bits = 0
        for (ch in cleaned) {
            val v = when (ch) {
                in 'A'..'Z' -> ch.code - 'A'.code
                in 'a'..'z' -> ch.code - 'a'.code + 26
                in '0'..'9' -> ch.code - '0'.code + 52
                '+', '-' -> 62
                '/', '_' -> 63
                else -> throw IllegalArgumentException("Invalid Base64 character: $ch")
            }
            buf = (buf shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                if (outPos < out.size) {
                    out[outPos++] = ((buf ushr bits) and 0xFF).toByte()
                }
            }
        }
        val bytes = if (outPos == out.size) out else out.copyOf(outPos)
        return String(bytes, Charsets.UTF_8)
    }
}
