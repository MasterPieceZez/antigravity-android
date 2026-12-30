package com.termux.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
class AntigravityV134Test {

    @Test
    fun bulkProxyPaste_parsesMultiLineWithPersianRemarksAndQuotaHeader() {
        val pasted = """
            📊 باقیمانده اشتراک: 24.5 GB | 12 روز
            vless://00000000-0000-0000-0000-000000000000@127.0.0.1:443?encryption=none#⏳ باقیمانده 24 گیگ
            vless://11111111-2222-3333-4444-555555555555@de1.example.com:443?security=reality&pbk=PUB1&sni=example.com#🇩🇪 آلمان ۱ - پرسرعت
            trojan://secretPass@nl1.example.com:443?sni=nl1.example.com#🇳🇱 هلند ۲
            ss://YWVzLTI1Ni1nY206cGFzcw==@fi1.example.com:8388#🇫🇮 فنلاند ۳
        """.trimIndent()

        val extracted = V2RayConfigBuilder.extractBulkProxyInputs(pasted)
        assertEquals(4, extracted.links.size)
        assertNotNull(extracted.infoBanner)
        assertTrue(extracted.infoBanner!!.contains("24.5 GB"))

        val parsedDummy = V2RayConfigBuilder.parseShareLinkOrJson(extracted.links[0]).getOrThrow()
        assertTrue(V2RayConfigBuilder.isDummyInfoNode(parsedDummy))

        val parsedDe = V2RayConfigBuilder.parseShareLinkOrJson(extracted.links[1]).getOrThrow()
        assertFalse(V2RayConfigBuilder.isDummyInfoNode(parsedDe))
        assertEquals("🇩🇪 آلمان ۱ - پرسرعت", parsedDe.name)

        val parsedNl = V2RayConfigBuilder.parseShareLinkOrJson(extracted.links[2]).getOrThrow()
        assertFalse(V2RayConfigBuilder.isDummyInfoNode(parsedNl))
        assertEquals("🇳🇱 هلند ۲", parsedNl.name)
    }

    @Test
    fun bulkProxyPaste_decodesBase64MultiNodeBlob() {
        val raw = listOf(
            "vless://aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee@a.example.com:443#Node Alpha",
            "trojan://pw123@b.example.com:443#Node Beta"
        ).joinToString("\n")
        val b64 = Base64.getEncoder().encodeToString(raw.toByteArray(Charsets.UTF_8))

        val extracted = V2RayConfigBuilder.extractBulkProxyInputs(b64)
        assertEquals(2, extracted.links.size)
        assertEquals("Node Alpha", V2RayConfigBuilder.parseShareLinkOrJson(extracted.links[0]).getOrThrow().name)
        assertEquals("Node Beta", V2RayConfigBuilder.parseShareLinkOrJson(extracted.links[1]).getOrThrow().name)
    }

    @Test
    fun parseSubscriptionUserinfo_parsesTrafficAndExpiry() {
        val header = "upload=1073741824; download=2147483648; total=53687091200; expire=1893456000"
        val info = V2RayConfigBuilder.parseSubscriptionUserinfo(header)
        assertNotNull(info)
        assertEquals(1073741824L, info!!.uploadBytes)
        assertEquals(2147483648L, info.downloadBytes)
        assertEquals(53687091200L, info.totalBytes)
        assertEquals(1893456000L, info.expireEpochSec)
    }

    @Test
    fun xrayConfig_appliesTlsFragmentAndBypassIranRules() {
        val tmpDir = File.createTempFile("agy_geo_test", "").apply { delete(); mkdirs() }
        try {
            File(tmpDir, "geoip.dat").writeBytes(byteArrayOf(1))
            File(tmpDir, "geosite.dat").writeBytes(byteArrayOf(1))
            val uri = "vless://11111111-2222-3333-4444-555555555555@edge.example.com:443?security=tls&sni=edge.example.com#TLS"
            val opts = ProxyAdvancedOptions(tlsFragmentEnabled = true, bypassIranEnabled = true, bypassLanEnabled = true)
            val json = JSONObject(
                V2RayConfigBuilder.buildFullXrayConfigJson(uri, options = opts, assetDir = tmpDir).getOrThrow()
            )
            val outbounds = json.getJSONArray("outbounds")
            val proxyOut = outbounds.getJSONObject(0)
            assertEquals("fragment", proxyOut.getJSONObject("streamSettings").getJSONObject("sockopt").getString("dialerProxy"))
            var hasFragmentOutbound = false
            for (i in 0 until outbounds.length()) {
                if (outbounds.getJSONObject(i).optString("tag") == "fragment") hasFragmentOutbound = true
            }
            assertTrue(hasFragmentOutbound)

            val rules = json.getJSONObject("routing").getJSONArray("rules")
            val rulesStr = rules.toString()
            assertTrue(rulesStr.contains("domain:ir"))
            assertTrue(rulesStr.contains("geosite:category-ir"))
            assertTrue(rulesStr.contains("geoip:ir"))
            assertEquals("IPIfNonMatch", json.getJSONObject("routing").getString("domainStrategy"))
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun multiNodeLatencyConfig_mapsEachProfileToDistinctLocalPort() {
        val p1 = ProxyProfile("id1", "N1", "vless", "vless://11111111-2222-3333-4444-555555555555@a.example.com:443#N1", "a.example.com", 443)
        val p2 = ProxyProfile("id2", "N2", "trojan", "trojan://pw@b.example.com:443#N2", "b.example.com", 443)
        val (cfgJson, portMap) = V2RayConfigBuilder.buildMultiNodeLatencyConfigJson(listOf(p1, p2), basePort = 20900)
        assertEquals(20900, portMap["id1"])
        assertEquals(20901, portMap["id2"])
        val root = JSONObject(cfgJson)
        assertEquals(2, root.getJSONArray("inbounds").length())
        assertEquals(2, root.getJSONObject("routing").getJSONArray("rules").length())
    }

    @Test
    fun fontManager_buildsWebViewCssWithSelectedFontsAndLineHeight() {
        val css = AntigravityFontManager.buildWebViewFontCss(
            uiFont = AntigravityFontManager.UI_FONTS.first(),
            rtlFont = AntigravityFontManager.RTL_FONTS.first(),
            codeFont = AntigravityFontManager.CODE_FONTS.first(),
            lineHeight = LineHeightPreset.RELAXED
        )
        assertTrue(css.contains("PlusJakartaSans.woff2"))
        assertTrue(css.contains("Vazirmatn-NL.woff2"))
        assertTrue(css.contains("JetBrainsMono.woff2"))
        assertTrue(css.contains("--agy-line-height:1.68"))
    }

    @Test
    fun insertTextToComposerJs_escapesQuotesAndNewlines() {
        val js = AntigravityJsBridge.buildInsertTextToComposerJs("Hello \"world\"\nline 2")
        assertTrue(js.contains("Hello \\\"world\\\"\\nline 2"))
        assertTrue(js.contains("HTMLTextAreaElement"))
    }

    @Test
    fun accountProfile_displayTitleAndCooldownMinutes() {
        val now = 1_000_000L
        val acc = AccountProfile(
            id = "a1",
            email = "dev@example.com",
            addedAt = now,
            lastUsedAt = now,
            cooldownUntil = now + 150_000L,
            nickname = "Work"
        )
        assertEquals("Work · dev@example.com", acc.displayTitle())
        assertTrue(acc.isInCooldown(now))
        assertEquals(3, acc.remainingCooldownMinutes(now))
    }
}
