package com.termux.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
class AntigravityProxyTest {

    @Test
    fun parseVlessReality_buildsValidXrayConfig() {
        val uri = "vless://11111111-2222-3333-4444-555555555555@edge.example.com:443" +
            "?encryption=none&security=reality&sni=www.cloudflare.com&fp=chrome" +
            "&pbk=ABCDEF123456&sid=01ab&flow=xtls-rprx-vision&type=tcp#DE-Reality"
        val parsed = V2RayConfigBuilder.parseShareLinkOrJson(uri).getOrThrow()
        assertEquals("vless", parsed.protocol)
        assertEquals("DE-Reality", parsed.name)
        assertEquals("edge.example.com", parsed.server)
        assertEquals(443, parsed.port)

        val fullJson = V2RayConfigBuilder.buildFullXrayConfigJson(uri, socksPort = 10808, httpPort = 10809).getOrThrow()
        val root = JSONObject(fullJson)
        val inbounds = root.getJSONArray("inbounds")
        assertEquals(2, inbounds.length())
        assertEquals(10808, inbounds.getJSONObject(0).getInt("port"))
        assertEquals(10809, inbounds.getJSONObject(1).getInt("port"))

        val proxyOutbound = root.getJSONArray("outbounds").getJSONObject(0)
        assertEquals("vless", proxyOutbound.getString("protocol"))
        val reality = proxyOutbound.getJSONObject("streamSettings").getJSONObject("realitySettings")
        assertEquals("www.cloudflare.com", reality.getString("serverName"))
        assertEquals("ABCDEF123456", reality.getString("publicKey"))
        assertEquals("01ab", reality.getString("shortId"))
        assertTrue(root.has("routing"))
    }

    @Test
    fun parseVlessWsTls_parsesHostAndPath() {
        val uri = "vless://aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee@cdn.example.com:8443" +
            "?type=ws&security=tls&sni=cdn.example.com&host=ws.example.com&path=%2Fws-ray#WS-Node"
        val parsed = V2RayConfigBuilder.parseShareLinkOrJson(uri).getOrThrow()
        assertEquals("vless", parsed.protocol)
        val ws = parsed.outboundJson.getJSONObject("streamSettings").getJSONObject("wsSettings")
        assertEquals("/ws-ray", ws.getString("path"))
        assertEquals("ws.example.com", ws.getString("host"))
        assertFalse(parsed.outboundJson.getJSONObject("settings").has("vnext"))
    }

    @Test
    fun parseVmess_decodesBase64Json() {
        val json = JSONObject()
            .put("v", "2")
            .put("ps", "NL-VMess")
            .put("add", "nl.example.org")
            .put("port", "443")
            .put("id", "99999999-8888-7777-6666-555555555555")
            .put("aid", "0")
            .put("net", "ws")
            .put("host", "nl.example.org")
            .put("path", "/vm")
            .put("tls", "tls")
            .toString()
        val uri = "vmess://" + Base64.getEncoder().encodeToString(json.toByteArray(Charsets.UTF_8))
        val parsed = V2RayConfigBuilder.parseShareLinkOrJson(uri).getOrThrow()
        assertEquals("vmess", parsed.protocol)
        assertEquals("NL-VMess", parsed.name)
        assertEquals("nl.example.org", parsed.server)
        assertEquals(443, parsed.port)
    }

    @Test
    fun parseTrojanGrpc_parsesServiceNameAndPassword() {
        val uri = "trojan://superPass123@tr.example.com:443?type=grpc&serviceName=mygrpc&sni=tr.example.com#Trojan-gRPC"
        val parsed = V2RayConfigBuilder.parseShareLinkOrJson(uri).getOrThrow()
        assertEquals("trojan", parsed.protocol)
        assertEquals("Trojan-gRPC", parsed.name)
        val grpc = parsed.outboundJson.getJSONObject("streamSettings").getJSONObject("grpcSettings")
        assertEquals("mygrpc", grpc.getString("serviceName"))
    }

    @Test
    fun parseShadowsocks_sip002AndLegacy() {
        val creds = Base64.getUrlEncoder().withoutPadding()
            .encodeToString("aes-256-gcm:mySecretPw".toByteArray(Charsets.UTF_8))
        val sip002 = "ss://$creds@ss.example.com:8388#SS-SIP002"
        val p1 = V2RayConfigBuilder.parseShareLinkOrJson(sip002).getOrThrow()
        assertEquals("ss", p1.protocol)
        assertEquals("SS-SIP002", p1.name)
        assertEquals("ss.example.com", p1.server)
        assertEquals(8388, p1.port)

        val legacyPayload = Base64.getEncoder()
            .encodeToString("chacha20-ietf-poly1305:pw2@legacy.example.com:9443".toByteArray(Charsets.UTF_8))
        val p2 = V2RayConfigBuilder.parseShareLinkOrJson("ss://$legacyPayload#Legacy").getOrThrow()
        assertEquals("legacy.example.com", p2.server)
        assertEquals(9443, p2.port)
    }

    @Test
    fun buildFullXrayConfigJson_overridesRawJsonInbounds() {
        val rawJson = """
            {
              "remarks": "Custom Xray",
              "inbounds": [{"port": 9999, "protocol": "socks"}],
              "outbounds": [{
                "tag": "proxy",
                "protocol": "vless",
                "settings": {"vnext": [{"address": "1.2.3.4", "port": 443, "users": [{"id": "abc"}]}]}
              }]
            }
        """.trimIndent()
        val parsed = V2RayConfigBuilder.parseShareLinkOrJson(rawJson).getOrThrow()
        assertEquals("Custom Xray", parsed.name)
        val built = JSONObject(V2RayConfigBuilder.buildFullXrayConfigJson(rawJson, 10808, 10809).getOrThrow())
        val inbounds = built.getJSONArray("inbounds")
        assertEquals(10808, inbounds.getJSONObject(0).getInt("port"))
        assertEquals(10809, inbounds.getJSONObject(1).getInt("port"))
        val proxyOut = built.getJSONArray("outbounds").getJSONObject(0)
        assertFalse(proxyOut.getJSONObject("settings").has("vnext"))
        assertEquals("1.2.3.4", proxyOut.getJSONObject("settings").getString("address"))
        assertEquals("abc", proxyOut.getJSONObject("settings").getString("id"))
        assertTrue(built.has("routing"))
    }

    @Test
    fun subscriptionBody_decodesBase64AndFiltersSupportedLinks() {
        val content = """
            vless://11111111-2222-3333-4444-555555555555@a.example.com:443#One
            http://ignored.example.com/foo
            trojan://pass@b.example.com:443#Two
        """.trimIndent()
        val encoded = Base64.getEncoder().encodeToString(content.toByteArray(Charsets.UTF_8))
        val parsed = V2RayConfigBuilder.parseSubscriptionBody(encoded)
        assertEquals(2, parsed.size)
        assertTrue(parsed[0].startsWith("vless://"))
        assertTrue(parsed[1].startsWith("trojan://"))
    }

    @Test
    fun dgstAndAbiHelpers_matchOfficialXrayFormat() {
        val dgst = """
            MD5= 2e6eba61e5901bf311d4d3b417da1e49
            SHA2-256= EDCEFC25B9B3195B11E18624C8269A969D6AABC39C6298A9A5AB29DE15D46F3B
        """.trimIndent()
        assertEquals(
            "edcefc25b9b3195b11e18624c8269a969d6aabc39c6298a9a5ab29de15d46f3b",
            V2RayConfigBuilder.parseDgstSha256(dgst)
        )
        assertEquals("Xray-android-arm64-v8a.zip", V2RayConfigBuilder.selectXrayAssetName(arrayOf("arm64-v8a")))
        assertEquals("Xray-android-amd64.zip", V2RayConfigBuilder.selectXrayAssetName(arrayOf("x86_64")))
        assertNull(V2RayConfigBuilder.selectXrayAssetName(arrayOf("armeabi-v7a")))
    }

    @Test
    fun proxyEnvVars_includeLocalhostBypass() {
        val env = V2RayConfigBuilder.buildProxyEnvVars(httpPort = 10809, socksPort = 10808)
        assertEquals("http://127.0.0.1:10809", env["HTTPS_PROXY"])
        assertEquals("socks5h://127.0.0.1:10808", env["ALL_PROXY"])
        assertNotNull(env["NO_PROXY"])
        assertTrue(env["NO_PROXY"]!!.contains("127.0.0.1"))
        assertTrue(env["NO_PROXY"]!!.contains("localhost"))
    }

    @Test
    fun logRedactor_masksV2RayUrisAndJsonCredentials() {
        val raw = """
            Added vless://11111111-2222-3333-4444-555555555555@secret.host:443?pbk=PUBKEY123#MyNode
            {"id":"11111111-2222-3333-4444-555555555555","password":"trojanSecret","publicKey":"realPub","shortId":"abcd"}
            {"id":"session-42"}
        """.trimIndent()
        val redacted = AntigravityLogRedactor.redact(raw)
        assertFalse(redacted.contains("secret.host"))
        assertFalse(redacted.contains("11111111-2222-3333-4444-555555555555"))
        assertFalse(redacted.contains("trojanSecret"))
        assertFalse(redacted.contains("realPub"))
        assertFalse(redacted.contains("abcd"))
        assertTrue(redacted.contains("[REDACTED_PROXY_URI]"))
        assertTrue(redacted.contains("session-42"))
    }

    @Test
    fun parseVless_handlesUnescapedFragmentSpacesAndIpv6Brackets() {
        val uri = "vless://11111111-2222-3333-4444-555555555555@[2001:db8::1]:443" +
            "?type=xhttp&security=reality&sni=example.com&pbk=PUBKEY&pqv=MLDSAKEY" +
            "&extra=%7B%22scMaxEachPostBytes%22%3A1000000%7D#IR | Fast Node [1]"
        val parsed = V2RayConfigBuilder.parseShareLinkOrJson(uri).getOrThrow()
        assertEquals("2001:db8::1", parsed.server)
        assertEquals("IR | Fast Node [1]", parsed.name)
        val stream = parsed.outboundJson.getJSONObject("streamSettings")
        assertEquals("MLDSAKEY", stream.getJSONObject("realitySettings").getString("mldsa65Verify"))
        assertEquals(1000000, stream.getJSONObject("xhttpSettings").getJSONObject("extra").getInt("scMaxEachPostBytes"))
    }

    @Test
    fun customJsonRouting_prependsLoopbackBypassAndEnablesHttpSniffing() {
        val rawJson = """
            {
              "outbounds": [{
                "tag": "proxy",
                "protocol": "vless",
                "settings": {"vnext": [{"address": "1.2.3.4", "port": 443, "users": [{"id": "abc"}]}]}
              }],
              "routing": {
                "rules": [{"type": "field", "port": "1-65535", "outboundTag": "proxy"}]
              }
            }
        """.trimIndent()
        val built = JSONObject(V2RayConfigBuilder.buildFullXrayConfigJson(rawJson).getOrThrow())
        val inbounds = built.getJSONArray("inbounds")
        assertEquals(20808, inbounds.getJSONObject(0).getInt("port"))
        assertEquals(20809, inbounds.getJSONObject(1).getInt("port"))
        assertTrue(inbounds.getJSONObject(1).getJSONObject("sniffing").getBoolean("enabled"))
        val firstRule = built.getJSONObject("routing").getJSONArray("rules").getJSONObject(0)
        assertEquals("direct", firstRule.getString("outboundTag"))
        assertEquals("127.0.0.0/8", firstRule.getJSONArray("ip").getString(0))
    }

    @Test
    fun generatedXrayConfig_includesDefaultDoHDnsBlock() {
        val uri = "vless://11111111-2222-3333-4444-555555555555@edge.example.com:443?security=tls#DNS-Test"
        val built = JSONObject(V2RayConfigBuilder.buildFullXrayConfigJson(uri).getOrThrow())
        val dns = built.getJSONObject("dns")
        val servers = dns.getJSONArray("servers")
        assertEquals("https://1.1.1.1/dns-query", servers.getString(0))
        assertEquals("localhost", servers.getString(2))
    }

    @Test
    fun extractShareableProxyInputs_findsMultipleLinksInSharedMessage() {
        val shared = """
            Check these servers:
            vless://11111111-1111-1111-1111-111111111111@example.com:443?type=ws#Node1
            and trojan://secret@example.org:443#Node2
            duplicate: vless://11111111-1111-1111-1111-111111111111@example.com:443?type=ws#Node1
        """.trimIndent()
        val found = AntigravityProxyManager.extractShareableProxyInputs(shared)
        assertEquals(2, found.size)
        assertTrue(found[0].startsWith("vless://"))
        assertTrue(found[1].startsWith("trojan://"))
        assertTrue(AntigravityProxyManager.extractShareableProxyInputs("https://example.com/article").isEmpty())
    }

    @Test
    fun parseShadowsocks_handlesAtSignInPasswordAndQueryParams() {
        val uri = "ss://aes-256-gcm:p@ss@word@ss.example.com:8388?plugin=obfs-local%3Bobfs-host%3Dfoo@bar#SS-AtSign"
        val parsed = V2RayConfigBuilder.parseShareLinkOrJson(uri).getOrThrow()
        assertEquals("ss", parsed.protocol)
        assertEquals("SS-AtSign", parsed.name)
        assertEquals("ss.example.com", parsed.server)
        assertEquals(8388, parsed.port)
        val settings = parsed.outboundJson.getJSONObject("settings")
        assertFalse(settings.has("servers"))
        assertEquals("ss.example.com", settings.getString("address"))
        assertEquals(8388, settings.getInt("port"))
        assertEquals("aes-256-gcm", settings.getString("method"))
        assertEquals("p@ss@word", settings.getString("password"))
    }

    @Test
    fun allFourProtocols_emitFlatXray26OutboundSettings() {
        val vless = V2RayConfigBuilder.parseShareLinkOrJson(
            "vless://11111111-2222-3333-4444-555555555555@v.example.com:443?encryption=none#V"
        ).getOrThrow().outboundJson.getJSONObject("settings")
        assertFalse(vless.has("vnext"))
        assertEquals("v.example.com", vless.getString("address"))

        val vmJson = JSONObject().put("v", "2").put("add", "m.example.com").put("port", 443)
            .put("id", "22222222-2222-2222-2222-222222222222").toString()
        val vmess = V2RayConfigBuilder.parseShareLinkOrJson(
            "vmess://" + Base64.getEncoder().encodeToString(vmJson.toByteArray(Charsets.UTF_8))
        ).getOrThrow().outboundJson.getJSONObject("settings")
        assertFalse(vmess.has("vnext"))
        assertEquals("m.example.com", vmess.getString("address"))

        val trojan = V2RayConfigBuilder.parseShareLinkOrJson(
            "trojan://pw@t.example.com:443#T"
        ).getOrThrow().outboundJson.getJSONObject("settings")
        assertFalse(trojan.has("servers"))
        assertEquals("t.example.com", trojan.getString("address"))
        assertEquals("pw", trojan.getString("password"))
    }
}
