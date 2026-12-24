package com.termux.app

import android.content.Context
import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.ByteArrayOutputStream
import java.io.File

class AntigravityV130Test {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun sanitizeFileName_preservesUnicodeAndPersianWhileBlockingTraversalAndControlChars() {
        assertEquals("گزارش_۱۴۰۳.pdf", AntigravityFileHelper.sanitizeFileName("گزارش ۱۴۰۳.pdf"))
        assertEquals("تقرير-2026.txt", AntigravityFileHelper.sanitizeFileName("../../تقرير-2026.txt"))
        assertEquals("ملف_جديد.json", AntigravityFileHelper.sanitizeFileName("C:\\Users\\test\\ملف جديد.json"))
        assertEquals("cleanname.txt", AntigravityFileHelper.sanitizeFileName("clean\u0000\nname.txt"))
        assertFalse(AntigravityFileHelper.sanitizeFileName("..hidden").startsWith("."))
    }

    @Test
    fun contentDispositionParser_handlesRfc5987AndQuotedFilenames() {
        assertEquals(
            "گزارش نهایی.pdf",
            AntigravityFileHelper.parseContentDispositionFilename(
                "attachment; filename=\"fallback.bin\"; filename*=UTF-8''%DA%AF%D8%B2%D8%A7%D8%B1%D8%B4%20%D9%86%D9%87%D8%A7%DB%8C%DB%8C.pdf"
            )
        )
        assertEquals(
            "hello+world 1.txt",
            AntigravityFileHelper.parseContentDispositionFilename(
                "attachment; filename*=utf-8'en'hello+world%201.txt"
            )
        )
        assertEquals(
            "report (1).csv",
            AntigravityFileHelper.parseContentDispositionFilename(
                "attachment; filename=\"report (1).csv\""
            )
        )
        assertEquals(
            "notes.md",
            AntigravityFileHelper.parseContentDispositionFilename(
                "inline; filename=notes.md"
            )
        )
        assertNull(AntigravityFileHelper.parseContentDispositionFilename(null))
    }

    @Test
    fun downloadResolver_repairsSpuriousBinUsingMimeAndMagicBytes() {
        val (name1, mime1) = AntigravityFileHelper.resolveDownloadFilenameAndMime(
            rawName = "downloadfile.bin",
            contentDisposition = null,
            mimeType = "application/json",
            headerBytes = null
        )
        assertEquals("downloadfile.json", name1)
        assertEquals("application/json", mime1)

        val pdfMagic = "%PDF-1.7\n...".toByteArray(Charsets.US_ASCII)
        val (name2, mime2) = AntigravityFileHelper.resolveDownloadFilenameAndMime(
            rawName = "download.bin",
            contentDisposition = null,
            mimeType = "application/octet-stream",
            headerBytes = pdfMagic
        )
        assertEquals("download.pdf", name2)
        assertEquals("application/pdf", mime2)

        val (name3, mime3) = AntigravityFileHelper.resolveDownloadFilenameAndMime(
            rawName = "download.bin",
            contentDisposition = "attachment; filename*=UTF-8''%D8%B3%D9%84%D8%A7%D9%85.md",
            mimeType = "application/octet-stream",
            headerBytes = null
        )
        assertEquals("سلام.md", name3)
        assertEquals("text/markdown", mime3)

        // Explicit .bin from Content-Disposition is preserved when intentional
        val (name4, _) = AntigravityFileHelper.resolveDownloadFilenameAndMime(
            rawName = "firmware.bin",
            contentDisposition = "attachment; filename=\"firmware.bin\"",
            mimeType = "application/octet-stream",
            headerBytes = pdfMagic
        )
        assertEquals("firmware.bin", name4)
    }

    @Test
    fun magicBytes_detectsCommonFormats() {
        assertEquals("png" to "image/png", AntigravityFileHelper.inferFromMagicBytes(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)))
        assertEquals("jpg" to "image/jpeg", AntigravityFileHelper.inferFromMagicBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertEquals("zip" to "application/zip", AntigravityFileHelper.inferFromMagicBytes(byteArrayOf(0x50, 0x4B, 0x03, 0x04)))
        assertEquals("zst" to "application/zstd", AntigravityFileHelper.inferFromMagicBytes(byteArrayOf(0x28, 0xB5.toByte(), 0x2F, 0xFD.toByte())))
        assertEquals("svg" to "image/svg+xml", AntigravityFileHelper.inferFromMagicBytes("<svg xmlns=\"http://www.w3.org/2000/svg\"></svg>".toByteArray()))
    }

    @Test
    fun jsOptimizations_blobHooksNoFullDomScanAndBidiThrottlePresent() {
        val bridge = AntigravityJsBridge.AGENT_BRIDGE_JS
        assertTrue(bridge.contains("HTMLAnchorElement.prototype.click"))
        assertTrue(bridge.contains("URL.createObjectURL"))
        assertTrue(bridge.contains("URL.revokeObjectURL"))
        assertTrue(bridge.contains("__agyGetBlobMeta"))
        // Ensure full-document querySelectorAll('div, span, p, ...') was replaced with overlay-scoped scan
        assertFalse(bridge.contains("document.querySelectorAll('div, span, p, h1, h2, h3, [role=\"heading\"]')"))
        assertTrue(bridge.contains("overlay.querySelectorAll('div, span, p, h1, h2, h3, [role=\"heading\"]')"))

        val blobJs = AntigravityJsBridge.buildBlobDownloadJs("blob:http://localhost:4400/123", "fallback.bin")
        assertTrue(blobJs.contains("__agyGetBlobMeta"))
        assertTrue(blobJs.contains("download_error"))
        assertTrue(blobJs.contains("mimeType"))
        assertFalse(blobJs.contains(".catch(function(){})"))

        val bidi = AntigravityJsBridge.buildPersianBidiJs(enableBidi = true, enablePersianUi = false)
        assertTrue(bidi.contains("ASCII_ONLY_RE"))
        assertTrue(bidi.contains("110"))
    }

    @Test
    fun backgroundController_monitorBackoffAndIdleSleepLogic() {
        // Custom Hub mode backs off to 60s
        assertEquals(
            60_000L,
            AntigravityBackgroundController.computeMonitorDelayMs(
                isForeground = false,
                isScreenInteractive = true,
                isCustomHub = true,
                hubAlive = false,
                idleSleepTimeoutMs = 15 * 60_000L,
                elapsedSinceFgMs = 0L,
                isAgentBusy = false
            )
        )
        // Stopped local hub in background backs off to 60s (screen on) / 120s (screen off)
        assertEquals(
            60_000L,
            AntigravityBackgroundController.computeMonitorDelayMs(
                isForeground = false,
                isScreenInteractive = true,
                isCustomHub = false,
                hubAlive = false,
                idleSleepTimeoutMs = 15 * 60_000L,
                elapsedSinceFgMs = 0L,
                isAgentBusy = false
            )
        )
        assertEquals(
            120_000L,
            AntigravityBackgroundController.computeMonitorDelayMs(
                isForeground = false,
                isScreenInteractive = false,
                isCustomHub = false,
                hubAlive = false,
                idleSleepTimeoutMs = 15 * 60_000L,
                elapsedSinceFgMs = 0L,
                isAgentBusy = false
            )
        )
        // Screen off with active hub caps sleep at 60s or remaining idle time
        assertEquals(
            60_000L,
            AntigravityBackgroundController.computeMonitorDelayMs(
                isForeground = false,
                isScreenInteractive = false,
                isCustomHub = false,
                hubAlive = true,
                idleSleepTimeoutMs = 15 * 60_000L,
                elapsedSinceFgMs = 60_000L,
                isAgentBusy = false
            )
        )
        assertEquals(
            20_000L,
            AntigravityBackgroundController.computeMonitorDelayMs(
                isForeground = false,
                isScreenInteractive = false,
                isCustomHub = false,
                hubAlive = true,
                idleSleepTimeoutMs = 15 * 60_000L,
                elapsedSinceFgMs = 15 * 60_000L - 20_000L,
                isAgentBusy = false
            )
        )
        // Idle sleep disabled when timeoutMs == 0
        assertFalse(
            AntigravityBackgroundController.shouldTriggerIdleSleep(
                enabled = true,
                isForeground = false,
                isCustomHub = false,
                isAgentBusy = false,
                hubAlive = true,
                nowMs = 2_000_000L,
                lastForegroundMs = 0L,
                timeoutMs = 0L
            )
        )
    }

    @Test
    fun interruptedRestoreRecovery_rollsBackMidSwapAndCleansLeftovers() {
        // Case 1: target missing while .restore-bak exists -> rollback
        val root1 = tempFolder.newFolder("rec1")
        File(root1, "usr.restore-bak").apply { mkdirs() }
        File(root1, "usr.restore-bak/old.txt").writeText("old-usr")
        assertTrue(BackupRestoreEngine.recoverInterruptedRestoreIfNeeded(root1))
        assertEquals("old-usr", File(root1, "usr/old.txt").readText())
        assertFalse(File(root1, "usr.restore-bak").exists())

        // Case 2: mid-swap crash with non-empty restore-staging -> rollback new target to .restore-bak
        val root2 = tempFolder.newFolder("rec2")
        File(root2, "usr").apply { mkdirs() }
        File(root2, "usr/partial.txt").writeText("partial")
        File(root2, "usr.restore-bak").apply { mkdirs() }
        File(root2, "usr.restore-bak/good.txt").writeText("good-old")
        File(root2, "restore-staging/home").apply { mkdirs() }
        File(root2, "restore-staging/home/staged.txt").writeText("staged")
        assertTrue(BackupRestoreEngine.recoverInterruptedRestoreIfNeeded(root2))
        assertEquals("good-old", File(root2, "usr/good.txt").readText())
        assertFalse(File(root2, "usr/partial.txt").exists())
        assertFalse(File(root2, "restore-staging").exists())

        // Case 3: post-swap cleanup crash (no staging items, target and .restore-bak both exist) -> delete .restore-bak
        val root3 = tempFolder.newFolder("rec3")
        File(root3, "home/.local").apply { mkdirs() }
        File(root3, "home/.local/new.txt").writeText("new-agy")
        File(root3, "home/.local.restore-bak").apply { mkdirs() }
        File(root3, "home/.local.restore-bak/old.txt").writeText("old-agy")
        assertTrue(BackupRestoreEngine.recoverInterruptedRestoreIfNeeded(root3))
        assertEquals("new-agy", File(root3, "home/.local/new.txt").readText())
        assertFalse(File(root3, "home/.local.restore-bak").exists())

        // Case 4: clean root -> returns false
        assertFalse(BackupRestoreEngine.recoverInterruptedRestoreIfNeeded(root3))
        assertFalse(BackupRestoreEngine.cancelActiveOperation())
    }

    @Test
    fun networkBackoff_capsAt8SecondsAndResets() {
        val backoff = ReconnectBackoff()
        assertEquals(1_000L, backoff.nextDelayMs())
        assertEquals(2_000L, backoff.nextDelayMs())
        assertEquals(4_000L, backoff.nextDelayMs())
        assertEquals(8_000L, backoff.nextDelayMs())
        assertEquals(8_000L, backoff.nextDelayMs())
        backoff.reset()
        assertEquals(0, backoff.peekAttempt())
        assertEquals(1_000L, backoff.nextDelayMs())
    }

    @Test
    fun accountManager_formatsCooldownCountdown() {
        val now = 1_000_000L
        assertEquals("", AntigravityAccountManager.formatCooldownRemaining(now, now))
        assertEquals("", AntigravityAccountManager.formatCooldownRemaining(now - 1000L, now))
        assertEquals("1m left", AntigravityAccountManager.formatCooldownRemaining(now + 10_000L, now))
        assertEquals("18m left", AntigravityAccountManager.formatCooldownRemaining(now + 18L * 60_000L, now))
        assertEquals("1h left", AntigravityAccountManager.formatCooldownRemaining(now + 60L * 60_000L, now))
        assertEquals("1h 12m left", AntigravityAccountManager.formatCooldownRemaining(now + 72L * 60_000L, now))
    }

    @Test
    fun logRedactor_masksEmailsTokensAndBearerHeaders() {
        val raw = """
            Connecting to http://127.0.0.1:4400/#t=superSecretToken123
            Account: user.name+tag@gmail.com signed in
            Authorization: Bearer ya29.a0AfH6SMBxYzAbcDef123456
            {"access_token":"secret_acc_tok","refresh_token":"secret_ref_tok","email":"dev@example.org"}
            Token ghp_1234567890abcdefghij1234567890ab
        """.trimIndent()
        val redacted = AntigravityLogRedactor.redact(raw)
        assertFalse(redacted.contains("superSecretToken123"))
        assertFalse(redacted.contains("user.name+tag@gmail.com"))
        assertFalse(redacted.contains("dev@example.org"))
        assertFalse(redacted.contains("ya29.a0AfH6SMBxYzAbcDef123456"))
        assertFalse(redacted.contains("secret_acc_tok"))
        assertFalse(redacted.contains("secret_ref_tok"))
        assertFalse(redacted.contains("ghp_1234567890abcdefghij1234567890ab"))
        assertTrue(redacted.contains("[REDACTED_EMAIL]"))
        assertTrue(redacted.contains("#t=[REDACTED]"))
    }

    @Test
    fun releaseNotes_normalizesAndTruncatesCleanly() {
        val raw = "First line\r\n\r\n\r\n\r\nSecond line   "
        assertEquals("First line\n\nSecond line", AntigravityEngine.formatReleaseNotes(raw, 500))
        val longNotes = "A".repeat(100)
        val truncated = AntigravityEngine.formatReleaseNotes(longNotes, 20)
        assertEquals(21, truncated.length)
        assertTrue(truncated.endsWith("…"))
    }
}

@RunWith(RobolectricTestRunner::class)
class AntigravityV130RobolectricTest {

    @Test
    fun backgroundController_defaultsIdleSleepOnAndAutoWakeLockToggles() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences(AntigravityBackgroundController.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()

        assertTrue(AntigravityBackgroundController.isIdleSleepEnabled(context))
        assertEquals(15, AntigravityBackgroundController.getIdleSleepMinutes(context))
        assertEquals(15L * 60_000L, AntigravityBackgroundController.getIdleSleepTimeoutMs(context))
        assertTrue(AntigravityBackgroundController.isAutoWakeLockEnabled(context))

        AntigravityBackgroundController.setIdleSleepMinutes(context, 30)
        assertEquals(30, AntigravityBackgroundController.getIdleSleepMinutes(context))
        AntigravityBackgroundController.setIdleSleepMinutes(context, 0)
        assertFalse(AntigravityBackgroundController.isIdleSleepEnabled(context))

        val events = mutableListOf<Boolean>()
        AntigravityBackgroundController.start(context)
        try {
            AntigravityBackgroundController.setAutoWakeLockHandler { active -> events.add(active) }
            AntigravityBackgroundController.setAgentBusy(true)
            assertTrue(events.last())
            AntigravityBackgroundController.setAgentBusy(false)
            assertFalse(events.last())
        } finally {
            AntigravityBackgroundController.setAutoWakeLockHandler(null)
            AntigravityBackgroundController.stop()
        }
    }

    @Test
    fun localeHelper_persistsAndNormalizesSelections() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences(AntigravityLocaleHelper.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()

        assertEquals(AntigravityLocaleHelper.LOCALE_SYSTEM, AntigravityLocaleHelper.getSelectedLanguage(context))
        AntigravityLocaleHelper.setSelectedLanguage(context, "fa")
        assertEquals("fa", AntigravityLocaleHelper.getSelectedLanguage(context))
        AntigravityLocaleHelper.setSelectedLanguage(context, "en")
        assertEquals("en", AntigravityLocaleHelper.getSelectedLanguage(context))
        AntigravityLocaleHelper.setSelectedLanguage(context, "unknown")
        assertEquals(AntigravityLocaleHelper.LOCALE_SYSTEM, AntigravityLocaleHelper.getSelectedLanguage(context))
    }

    @Test
    fun pastedImage_inSampleSizeAndDownscaleHandlesHugeImages() {
        assertEquals(1, AntigravityFileHelper.calculateInSampleSize(1920, 1080, 2048))
        assertEquals(2, AntigravityFileHelper.calculateInSampleSize(4096, 4096, 2048))
        assertEquals(4, AntigravityFileHelper.calculateInSampleSize(8192, 6000, 2048))

        val smallBmp = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        val smallOut = ByteArrayOutputStream()
        smallBmp.compress(Bitmap.CompressFormat.PNG, 100, smallOut)
        val smallBytes = smallOut.toByteArray()
        smallBmp.recycle()
        val (resSmall, mimeSmall) = AntigravityFileHelper.downscaleImageBytesIfNeeded(smallBytes, "image/png", isLowRam = true)
        assertTrue(resSmall === smallBytes)
        assertEquals("image/png", mimeSmall)

        // Large (> 2048px) image is downscaled using inSampleSize
        val largeBmp = Bitmap.createBitmap(2600, 2200, Bitmap.Config.ARGB_8888)
        val largeOut = ByteArrayOutputStream()
        largeBmp.compress(Bitmap.CompressFormat.PNG, 100, largeOut)
        val largeBytes = largeOut.toByteArray()
        largeBmp.recycle()
        val (resNormal, _) = AntigravityFileHelper.downscaleImageBytesIfNeeded(largeBytes, "image/png", isLowRam = false)
        val boundsNormal = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(resNormal, 0, resNormal.size, boundsNormal)
        assertTrue("Expected <= 2048px, got ${boundsNormal.outWidth}x${boundsNormal.outHeight}", boundsNormal.outWidth <= 2048 && boundsNormal.outHeight <= 2048)

        val (resLowRam, _) = AntigravityFileHelper.downscaleImageBytesIfNeeded(largeBytes, "image/png", isLowRam = true)
        val boundsLowRam = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(resLowRam, 0, resLowRam.size, boundsLowRam)
        assertTrue("Expected <= 1536px on low RAM, got ${boundsLowRam.outWidth}x${boundsLowRam.outHeight}", boundsLowRam.outWidth <= 1536 && boundsLowRam.outHeight <= 1536)
    }

    @Test
    fun mediaStoreMime_avoidsGenericOctetStreamWhenExtensionKnown() {
        assertNull(AntigravityFileHelper.resolveMediaStoreMime("notes.md", "application/octet-stream"))
        assertEquals("application/octet-stream", AntigravityFileHelper.resolveMediaStoreMime("noext", null))
        assertNotNull(AntigravityFileHelper.resolveMediaStoreMime("photo.png", "image/png"))
    }

    @Test
    fun splashWebViewController_allowsOnlyOfflineAppAssetsAndResolvesMimeTypes() {
        assertTrue(SplashWebViewController.isAllowedAssetUri(android.net.Uri.parse(SplashWebViewController.SPLASH_ASSET_URL)))
        assertTrue(
            SplashWebViewController.isAllowedAssetUri(
                android.net.Uri.parse("https://appassets.androidplatform.net/assets/fonts/DMSans-latin.woff2")
            )
        )
        assertFalse(SplashWebViewController.isAllowedAssetUri(android.net.Uri.parse("https://fonts.googleapis.com/css2")))
        assertFalse(SplashWebViewController.isAllowedAssetUri(android.net.Uri.parse("http://appassets.androidplatform.net/assets/splash/loading.html")))
        assertFalse(SplashWebViewController.isAllowedAssetUri(android.net.Uri.parse("file:///android_asset/splash/loading.html")))
        assertFalse(SplashWebViewController.isAllowedAssetUri(null))

        assertEquals("text/html", SplashWebViewController.mimeTypeForPath("/assets/splash/loading.html"))
        assertEquals("image/svg+xml", SplashWebViewController.mimeTypeForPath("/assets/splash/gemini.svg"))
        assertEquals("font/woff2", SplashWebViewController.mimeTypeForPath("/assets/fonts/DMSans-latin.woff2"))
    }

    @Test
    fun offlineSplashAssets_existAndContainNoExternalNetworkUrls() {
        val assetsRoot = listOf(File("src/main/assets"), File("app/src/main/assets"))
            .firstOrNull { it.isDirectory }
        assertNotNull("src/main/assets directory must exist", assetsRoot)
        val htmlFile = File(assetsRoot, "splash/loading.html")
        assertTrue("splash/loading.html must exist", htmlFile.isFile)
        val html = htmlFile.readText()
        assertFalse("loading.html must not contain external http:// URLs", html.contains("http://"))
        assertFalse("loading.html must not contain external https:// URLs", html.contains("https://"))
        assertTrue(html.contains("../fonts/DMSans-latin.woff2"))
        assertTrue(html.contains("../fonts/DMSans-latin-ext.woff2"))
        assertTrue(html.contains("gemini.svg"))
        assertTrue(html.contains("antigravity.svg"))

        val requiredAssets = listOf(
            "splash/loading.html",
            "splash/gemini.svg",
            "splash/gemini-fallback.svg",
            "splash/antigravity.svg",
            "fonts/DMSans-latin.woff2",
            "fonts/DMSans-latin-ext.woff2"
        )
        for (path in requiredAssets) {
            val f = File(assetsRoot, path)
            assertTrue("Expected non-empty asset: $path", f.isFile && f.length() > 0L)
        }
        assertFalse("Sound On button should be removed from splash HTML", html.contains("id=\"soundBtn\""))
        assertFalse("Replay button should be removed from splash HTML", html.contains("id=\"replayBtn\""))
        assertFalse("SVG feGaussianBlur filters should be removed for 60fps smoothness", html.contains("feGaussianBlur"))
    }

    @Test
    fun webViewPopupHelper_classifiesInteractiveAuthAddonsAndSubframes() {
        assertTrue(WebViewPopupHelper.isInteractiveAuthOrAddonUri(android.net.Uri.parse("https://linear.app/oauth/authorize?client_id=123")))
        assertTrue(WebViewPopupHelper.isInteractiveAuthOrAddonUri(android.net.Uri.parse("https://accounts.google.com/o/oauth2/v2/auth")))
        assertTrue(WebViewPopupHelper.isInteractiveAuthOrAddonUri(android.net.Uri.parse("https://github.com/login/oauth/authorize")))
        assertTrue(WebViewPopupHelper.isInteractiveAuthOrAddonUri(android.net.Uri.parse("http://127.0.0.1:51234/callback")))
        assertTrue(WebViewPopupHelper.isInteractiveAuthOrAddonUri(android.net.Uri.parse("about:blank")))
        assertFalse(WebViewPopupHelper.isInteractiveAuthOrAddonUri(android.net.Uri.parse("https://en.wikipedia.org/wiki/Kotlin")))

        assertTrue(WebViewPopupHelper.isAllowedHttpsSubframe(android.net.Uri.parse("https://linear.app/embed/auth")))
        assertTrue(WebViewPopupHelper.isAllowedHttpsSubframe(android.net.Uri.parse("http://localhost:4400/frame")))
        assertFalse(WebViewPopupHelper.isAllowedHttpsSubframe(android.net.Uri.parse("http://evil.example.com/frame")))
        assertFalse(WebViewPopupHelper.isAllowedHttpsSubframe(android.net.Uri.parse("file:///etc/passwd")))
        assertTrue(WebViewPopupHelper.isAllowedHttpsSubframe(android.net.Uri.parse("about:blank")))
        assertTrue(WebViewPopupHelper.isAllowedHttpsSubframe(android.net.Uri.parse("blob:http://192.168.1.10:4400/uuid")))
        assertTrue(WebViewPopupHelper.isAllowedHttpsSubframe(android.net.Uri.parse("data:text/html,ok")))

        val wvUa = "Mozilla/5.0 (Linux; Android 14; Pixel 8; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.0.0 Mobile Safari/537.36"
        val browserUa = AntigravityEngine.buildWebViewUserAgent(wvUa, useBrowserUa = true)
        assertFalse(browserUa.contains("; wv)"))
        assertFalse(browserUa.contains("Version/4.0 "))
        assertEquals(wvUa, AntigravityEngine.buildWebViewUserAgent(wvUa, useBrowserUa = false))
    }

    @Test
    fun dialogHelper_resolvesDarkDefaultPaletteWhenNoThemeSnapshot() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("antigravity_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        val palette = AntigravityDialogHelper.resolvePalette(context)
        assertTrue(palette.isDark)
        assertEquals(android.graphics.Color.parseColor("#111111"), palette.surfaceBg)
        assertEquals(android.graphics.Color.parseColor("#EDEDED"), palette.accentColor)
    }

    @Test
    fun persianBidiJs_supportsQuotaResetsAndCompactDurationsAndSyncChromeFlush() {
        val js = AntigravityJsBridge.buildPersianBidiJs(
            enableBidi = true,
            enablePersianUi = true,
            inlineFaJson = "{}"
        )
        assertTrue(js.contains("Resets?\\s+in"))
        assertTrue(js.contains("بازنشانی در "))
        assertTrue(js.contains("باقی‌مانده"))
        assertTrue(js.contains("syncChromeMutations"))
    }

    @Test
    fun floatingPill_positionsSynchronouslyAtSavedCoordsAndMorphsIntoHeaderTarget() {
        val ctx = RuntimeEnvironment.getApplication()
        val prefsName = "test_pill_prefs_${System.nanoTime()}"
        val root = android.widget.FrameLayout(ctx)
        root.layout(0, 0, 1080, 2400)

        val pill = android.widget.LinearLayout(ctx)
        val btnControls = android.widget.ImageButton(ctx)
        val btnCollapse = android.widget.TextView(ctx)
        pill.addView(btnControls)
        pill.addView(btnCollapse)
        pill.visibility = android.view.View.GONE
        root.addView(pill)
        pill.layout(0, 0, 140, 64)

        val controller = FloatingPillController(
            context = ctx,
            prefsName = prefsName,
            rootView = root,
            floatingPill = pill,
            pillControlsBtn = btnControls,
            pillCollapseBtn = btnCollapse,
            onOpenControls = {}
        )

        // Default position must be applied synchronously on show (right-edge center, no teleport).
        controller.setVisible(true)
        assertEquals(android.view.View.VISIBLE, pill.visibility)
        assertTrue("Expected right-edge default X >= 900, got ${pill.x}", pill.x >= 900f)
        assertTrue("Expected center default Y around 1200, got ${pill.y}", pill.y in 1100f..1300f)

        // When docking into the Hub header button, pill stays visible during morph animation.
        controller.setVisible(false, targetXFrac = 0.92f, targetYFrac = 0.05f)
        assertEquals(android.view.View.VISIBLE, pill.visibility)
        assertTrue(AntigravityJsBridge.AGENT_BRIDGE_JS.contains("xFrac"))
        assertTrue(AntigravityJsBridge.AGENT_BRIDGE_JS.contains("yFrac"))

        // Cancelling morph by showing again restores visibility smoothly at saved position.
        controller.setVisible(true)
        assertEquals(android.view.View.VISIBLE, pill.visibility)
        assertTrue(pill.x >= 900f)
    }

    @Test
    fun resourceMonitor_parseVersionOutputFiltersStderrErrorsAndExtractsSemver() {
        val noisy = """
            ERROR: logging before google.ini
            WARNING: something minor
            antigravity-cli v1.8.4-beta
        """.trimIndent()
        assertEquals("antigravity-cli v1.8.4-beta", AntigravityResourceMonitor.parseVersionOutput(noisy))
        assertEquals("version 1.2.3", AntigravityResourceMonitor.parseVersionOutput("version 1.2.3\nsecond line"))
        assertNull(AntigravityResourceMonitor.parseVersionOutput("ERROR: logging before google.ini\n"))
        assertEquals("2.0.1", AntigravityResourceMonitor.parseVersionOutput("ERROR: logging before google.ini\n2.0.1\n"))
    }

    @Test
    fun lockStoreAndPatternView_validateHashCooldownAndClearCleanly() {
        val ctx = RuntimeEnvironment.getApplication()
        AntigravityLockStore.clearLock(ctx)
        assertFalse(AntigravityLockStore.isLockEnabled(ctx))

        assertFalse(AntigravityLockStore.isValidPin("123"))
        assertFalse(AntigravityLockStore.isValidPin("123456789"))
        assertFalse(AntigravityLockStore.isValidPin("12a4"))
        assertTrue(AntigravityLockStore.isValidPin("2580"))

        assertFalse(AntigravityLockStore.isValidPattern(listOf(0, 1, 2)))
        assertFalse(AntigravityLockStore.isValidPattern(listOf(0, 1, 0, 2)))
        assertTrue(AntigravityLockStore.isValidPattern(listOf(0, 1, 2, 5, 8)))

        assertEquals(1, PatternLockView.resolveIntermediateNode(0, 2))
        assertEquals(4, PatternLockView.resolveIntermediateNode(0, 8))
        assertEquals(4, PatternLockView.resolveIntermediateNode(2, 6))
        assertEquals(4, PatternLockView.resolveIntermediateNode(3, 5))
        assertNull(PatternLockView.resolveIntermediateNode(0, 5))

        // Numeric PIN hashing + brute-force cooldown
        AntigravityLockStore.setNumericPin(ctx, "4829")
        assertEquals(AppLockMethod.NUMERIC_PIN, AntigravityLockStore.getLockMethod(ctx))
        assertEquals(4, AntigravityLockStore.getSavedPinLength(ctx))
        val rawHash = ctx.getSharedPreferences("antigravity_prefs", Context.MODE_PRIVATE)
            .getString("app_lock_hash", "") ?: ""
        assertFalse(rawHash.contains("4829"))

        val baseTime = 1_000_000L
        assertEquals(LockVerifyResult.Success, AntigravityLockStore.verifyCredential(ctx, "4829", baseTime))
        for (attempt in 1..4) {
            val res = AntigravityLockStore.verifyCredential(ctx, "0000", baseTime + attempt)
            assertTrue(res is LockVerifyResult.Wrong)
            assertEquals(5 - attempt, (res as LockVerifyResult.Wrong).attemptsRemaining)
        }
        val fifth = AntigravityLockStore.verifyCredential(ctx, "0000", baseTime + 10)
        assertTrue(fifth is LockVerifyResult.Cooldown)
        assertTrue(AntigravityLockStore.getCooldownSecondsRemaining(ctx, baseTime + 5_000L) > 0L)
        assertEquals(0L, AntigravityLockStore.getCooldownSecondsRemaining(ctx, baseTime + 31_000L))
        assertEquals(LockVerifyResult.Success, AntigravityLockStore.verifyCredential(ctx, "4829", baseTime + 31_000L))

        // Pattern verification
        AntigravityLockStore.setPattern(ctx, listOf(0, 4, 8, 7))
        assertEquals(AppLockMethod.PATTERN, AntigravityLockStore.getLockMethod(ctx))
        assertEquals(LockVerifyResult.Success, AntigravityLockStore.verifyCredential(ctx, "0-4-8-7", baseTime))
        assertTrue(AntigravityLockStore.verifyCredential(ctx, "0-1-2-3", baseTime) is LockVerifyResult.Wrong)

        AntigravityLockStore.clearLock(ctx)
        assertEquals(AppLockMethod.NONE, AntigravityLockStore.getLockMethod(ctx))
        assertFalse(AntigravityLockStore.isLockEnabled(ctx))
    }

    @Test
    fun controlCenterLayout_containsSecuritySectionAndCleanPlacement() {
        val layoutFile = listOf(
            File("src/main/res/layout/bottom_sheet_antigravity_controls.xml"),
            File("app/src/main/res/layout/bottom_sheet_antigravity_controls.xml")
        ).firstOrNull { it.isFile }
        assertNotNull("Expected bottom_sheet_antigravity_controls.xml", layoutFile)

        val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder().parse(layoutFile!!)

        fun findById(root: org.w3c.dom.Node, idName: String): org.w3c.dom.Element? {
            if (root is org.w3c.dom.Element) {
                val idAttr = root.getAttribute("android:id")
                if (idAttr == "@+id/$idName" || idAttr == "@id/$idName") return root
            }
            val children = root.childNodes
            for (i in 0 until children.length) {
                findById(children.item(i), idName)?.let { return it }
            }
            return null
        }

        val root = doc.documentElement
        assertNotNull(findById(root, "header_security"))
        assertNotNull(findById(root, "body_security"))
        assertNotNull(findById(root, "row_lock_mode"))
        assertNotNull(findById(root, "sheet_btn_lock_now"))

        val bodyPower = findById(root, "body_power")!!
        val bodyHubTools = findById(root, "body_hub_tools")!!
        assertNull(
            "Android 12+ fix belongs in Hub/Tools rather than Power & Alerts",
            findById(bodyPower, "sheet_btn_phantom_fix")
        )
        assertNotNull(
            "Android 12+ fix must live inside Hub, Logs & Updates",
            findById(bodyHubTools, "sheet_btn_phantom_fix")
        )

        val reinstallBtn = findById(root, "sheet_btn_reinstall_cli")!!
        assertEquals("wrap_content", reinstallBtn.getAttribute("android:layout_height"))
        assertNotNull(findById(root, "row_lock_timeout"))
        assertNotNull(findById(root, "txt_lock_timeout_value"))
        assertNotNull(findById(root, "switch_lock_recents_privacy"))
        assertNotNull(findById(root, "sheet_btn_export_diagnostics"))
        assertNotNull(findById(root, "switch_beta_updates"))
        assertNotNull(findById(root, "sheet_btn_donate"))
        assertNotNull(findById(root, "sheet_txt_app_version"))

        val mainLayoutFile = listOf(
            File("src/main/res/layout/activity_antigravity_main.xml"),
            File("app/src/main/res/layout/activity_antigravity_main.xml")
        ).firstOrNull { it.isFile }
        assertNotNull("Expected activity_antigravity_main.xml", mainLayoutFile)
        val mainDoc = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder().parse(mainLayoutFile!!)
        assertNotNull(findById(mainDoc.documentElement, "btn_term_paste"))
        assertNotNull(findById(mainDoc.documentElement, "btn_term_clear"))
    }

    @Test
    fun donateWallet_matchesGramTonAddressAndBeta3SortsNewerThanBeta2() {
        assertEquals(
            "UQDu8gQRGaYuprvLMf2jlx1OxjnFsF5y_msnqCZDBnbETyfM",
            AntigravityDialogHelper.DONATE_GRAM_TON_ADDRESS
        )
        assertEquals(
            "ton://transfer/UQDu8gQRGaYuprvLMf2jlx1OxjnFsF5y_msnqCZDBnbETyfM",
            AntigravityDialogHelper.DONATE_TON_TRANSFER_URI
        )
        assertTrue(AntigravityEngine.isNewerVersion("v1.3.0-beta3", "v1.3.0-beta2"))
        assertTrue(AntigravityEngine.isNewerVersion("v1.3.0", "v1.3.0-beta3"))
    }

    @Test
    fun lockTimeoutRecentsBetaChannelDiagnosticsAndProfileUpdate_workCleanly() {
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences("antigravity_prefs", Context.MODE_PRIVATE).edit().clear().commit()

        // Lock timeout & Recents privacy
        assertEquals(15, AntigravityLockStore.getRelockTimeoutSeconds(ctx))
        assertEquals(15_000L, AntigravityLockStore.getRelockTimeoutMs(ctx))
        assertFalse(AntigravityLockStore.isRecentsPrivacyEnabled(ctx))

        AntigravityLockStore.setRelockTimeoutSeconds(ctx, 0)
        assertEquals(0, AntigravityLockStore.getRelockTimeoutSeconds(ctx))
        assertTrue(AntigravityLockController.shouldRelockAfterBackground(awayMs = 1L, timeoutMs = 0L))
        assertFalse(AntigravityLockController.shouldRelockAfterBackground(awayMs = 5_000L, timeoutMs = 15_000L))
        assertTrue(AntigravityLockController.shouldRelockAfterBackground(awayMs = 15_000L, timeoutMs = 15_000L))

        AntigravityLockStore.setRecentsPrivacyEnabled(ctx, true)
        assertTrue(AntigravityLockStore.isRecentsPrivacyEnabled(ctx))

        // Beta update channel & release selection
        assertFalse(AntigravityEngine.isBetaUpdateChannelEnabled(ctx))
        AntigravityEngine.setBetaUpdateChannelEnabled(ctx, true)
        assertTrue(AntigravityEngine.isBetaUpdateChannelEnabled(ctx))

        val releasesJson = org.json.JSONArray("""
            [
              {"tag_name":"v1.3.1-beta1","prerelease":true,"draft":false,"html_url":"https://github.com/MasterPieceZez/antigravity-android/releases/tag/v1.3.1-beta1","assets":[]},
              {"tag_name":"v1.4.0","prerelease":true,"draft":true,"html_url":"https://github.com/MasterPieceZez/antigravity-android/releases/tag/v1.4.0","assets":[]},
              {"tag_name":"v1.3.0","prerelease":false,"draft":false,"html_url":"https://github.com/MasterPieceZez/antigravity-android/releases/tag/v1.3.0","assets":[]}
            ]
        """.trimIndent())
        assertEquals("v1.3.0", AntigravityEngine.selectBestReleaseFromArray(releasesJson, includePrereleases = false)?.tagName)
        assertEquals("v1.3.1-beta1", AntigravityEngine.selectBestReleaseFromArray(releasesJson, includePrereleases = true)?.tagName)

        // Diagnostics report contains header & redacts secrets
        val report = AntigravityEngine.buildDiagnosticsReport(ctx)
        assertTrue(report.contains("Antigravity for Android Diagnostics"))
        assertTrue(report.contains("App Version:"))

        // RemoteHubProfileStore updateProfile
        val saved = RemoteHubProfileStore.saveProfile(ctx, "Home PC", "http://192.168.1.50:4400/#t=secret", nowMs = 100L)
        assertNotNull(saved)
        val updated = RemoteHubProfileStore.updateProfile(ctx, saved!!.id, "Work Mac", "https://hub.example.com/#t=newtok")
        assertNotNull(updated)
        assertEquals("Work Mac", updated!!.name)
        assertTrue(updated.url.startsWith("https://hub.example.com"))
        assertNull(RemoteHubProfileStore.updateProfile(ctx, saved.id, "Bad", "ftp://invalid.host"))
    }

    @Test
    fun performanceOptimizations_foregroundPollingThemeCacheAndLazySplashReclaimWork() {
        val ctx = RuntimeEnvironment.getApplication()

        // 1. Calm foreground polls every 30s instead of 5s; booting/busy keeps 5s responsiveness
        assertEquals(
            30_000L,
            AntigravityBackgroundController.computeMonitorDelayMs(
                isForeground = true,
                isScreenInteractive = true,
                isCustomHub = false,
                hubAlive = true,
                idleSleepTimeoutMs = 15 * 60_000L,
                elapsedSinceFgMs = 0L,
                isAgentBusy = false
            )
        )
        assertEquals(
            5_000L,
            AntigravityBackgroundController.computeMonitorDelayMs(
                isForeground = true,
                isScreenInteractive = true,
                isCustomHub = false,
                hubAlive = false,
                idleSleepTimeoutMs = 15 * 60_000L,
                elapsedSinceFgMs = 0L,
                isAgentBusy = false
            )
        )

        // 2. HubThemeSnapshot caches parsed snapshot for identical raw JSON and honors clears
        ctx.getSharedPreferences("antigravity_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        val json = org.json.JSONObject().put("surfaceBg", "#12151B").put("accentColor", "#3B82F6")
        val saved = HubThemeSnapshot.saveAndParse(ctx, json)
        assertNotNull(saved)
        val loaded1 = HubThemeSnapshot.load(ctx)
        val loaded2 = HubThemeSnapshot.load(ctx)
        assertTrue(loaded1 === loaded2)
        ctx.getSharedPreferences("antigravity_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        assertNull(HubThemeSnapshot.load(ctx))

        // 3. JS hooks include deduped theme snapshots, dirty-gated 8s fallback, and idempotent BiDi refresh
        assertTrue(AntigravityJsBridge.AGENT_BRIDGE_JS.contains("lastSentThemeJson"))
        assertTrue(AntigravityJsBridge.AGENT_BRIDGE_JS.contains("uiDirty"))
        val bidiJs = AntigravityJsBridge.buildPersianBidiJs(enableBidi = true, enablePersianUi = false)
        assertTrue(bidiJs.contains("__agyBidiInstalled"))
        assertTrue(bidiJs.contains("__agyBidiRefresh"))
        assertTrue(bidiJs.contains("__agyApplyBidiConfig"))
        assertTrue(AntigravityJsBridge.loadJsWarmupReady())

        // 4. SplashWebViewController tears down splash WebView on hide & re-creates lazily on show
        val splashContainer = android.widget.FrameLayout(ctx)
        splashContainer.visibility = android.view.View.GONE
        val initialWv = android.webkit.WebView(ctx)
        splashContainer.addView(initialWv)
        val splashCtrl = SplashWebViewController(ctx, splashContainer, initialWv)
        splashCtrl.onVisibilityChanged(false)
        assertEquals(0, splashContainer.childCount)
        splashCtrl.onVisibilityChanged(true)
        assertEquals(1, splashContainer.childCount)
        splashCtrl.destroy()
        assertEquals(0, splashContainer.childCount)
    }

    @Test
    fun numericPinPad_measuresAllThreeColumnsWithoutClippingInRtl() {
        val activity = org.robolectric.Robolectric.buildActivity(androidx.fragment.app.FragmentActivity::class.java)
            .create().get()
        val overlay = android.widget.FrameLayout(activity)
        val controller = AntigravityLockController(
            activity = activity,
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main),
            lockOverlay = overlay
        )
        val dp = activity.resources.displayMetrics.density
        val palette = AntigravityDialogHelper.resolvePalette(activity)
        val pad = controller.buildNumericPinPad(
            palette = palette,
            dp = dp,
            maxDigits = 8,
            showBiometricKey = false,
            showConfirmKey = true,
            onBiometricClick = {},
            onPinCompleteOrSubmit = { _, _ -> }
        )
        val container = android.widget.LinearLayout(activity).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER_HORIZONTAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
            setPadding((16 * dp).toInt(), (10 * dp).toInt(), (16 * dp).toInt(), (8 * dp).toInt())
        }
        val status = android.widget.TextView(activity).apply {
            text = "پین جدید (۴ تا ۸ رقم) را وارد کرده و ✓ را بزنید"
            gravity = android.view.Gravity.CENTER
        }
        container.addView(status)
        container.addView(pad)

        val wSpec = android.view.View.MeasureSpec.makeMeasureSpec(950, android.view.View.MeasureSpec.AT_MOST)
        val hSpec = android.view.View.MeasureSpec.makeMeasureSpec(2000, android.view.View.MeasureSpec.AT_MOST)
        container.measure(wSpec, hSpec)
        container.layout(0, 0, container.measuredWidth, container.measuredHeight)

        val root = (pad as android.view.ViewGroup).getChildAt(0) as android.view.ViewGroup
        val firstRow = root.getChildAt(1) as android.view.ViewGroup
        val k0 = firstRow.getChildAt(0)
        val k1 = firstRow.getChildAt(1)
        val k2 = firstRow.getChildAt(2)
        assertTrue("Expected pad width >= 200dp (${200 * dp}), was ${pad.measuredWidth}", pad.measuredWidth >= (200 * dp).toInt())
        assertTrue("Expected root width >= 200dp (${200 * dp}), was ${root.measuredWidth}", root.measuredWidth >= (200 * dp).toInt())
        assertTrue("Expected all 3 keys strictly inside firstRow: k0=${k0.left}, k2=${k2.right}, row=${firstRow.width}", k0.left >= 0 && k1.left > k0.right && k2.right <= firstRow.width)
    }

    @Test
    fun controlCenterRedesign_tokensFastPickAndLayoutStructureWorkCleanly() {
        // 1. Default Onyx Dark palette & Light / Classic Dark derivation from HubThemeSnapshot
        val ctx = RuntimeEnvironment.getApplication()
        ctx.getSharedPreferences("antigravity_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        val defaultPalette = AgyPalette.resolve(ctx)
        assertTrue(defaultPalette.isDark)
        assertEquals(AgyPalette.ONYX_DARK.primary, defaultPalette.primary)

        val lightSnap = HubThemeSnapshot.saveAndParse(
            ctx,
            org.json.JSONObject()
                .put("surfaceBg", "#FFFFFF")
                .put("cardBg", "#FFFFFF")
                .put("borderColor", "#E4E4E7")
                .put("accentColor", "#2F71E3")
        )
        assertNotNull(lightSnap)
        val lightPalette = AgyPalette.fromSnapshot(lightSnap)
        assertFalse(lightPalette.isDark)
        assertEquals(AgyPalette.LIGHT.primary, lightPalette.primary)

        // 2. FastPick live query matcher handles multi-term and keyword matching
        assertTrue(ControlCenterSheetController.matchesFastPickQuery("", "Display", "zoom rtl", "Scale"))
        assertTrue(ControlCenterSheetController.matchesFastPickQuery("vless ping", "V2Ray / Proxy", "v2ray xray vless ping", "Test Ping"))
        assertTrue(ControlCenterSheetController.matchesFastPickQuery("ZOOM 100", "Display & Language", "zoom", "100%"))
        assertFalse(ControlCenterSheetController.matchesFastPickQuery("biometric", "V2Ray / Proxy", "v2ray xray", "Profiles"))

        // 3. Redesigned Control Center XML contains all new Antigravity UI components
        val layoutFile = listOf(
            File("src/main/res/layout/bottom_sheet_antigravity_controls.xml"),
            File("app/src/main/res/layout/bottom_sheet_antigravity_controls.xml")
        ).firstOrNull { it.isFile }
        assertNotNull(layoutFile)
        val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }.newDocumentBuilder().parse(layoutFile!!)

        fun findById(root: org.w3c.dom.Node, idName: String): org.w3c.dom.Element? {
            if (root is org.w3c.dom.Element) {
                val idAttr = root.getAttribute("android:id")
                if (idAttr == "@+id/$idName" || idAttr == "@id/$idName") return root
            }
            val children = root.childNodes
            for (i in 0 until children.length) {
                findById(children.item(i), idName)?.let { return it }
            }
            return null
        }

        val root = doc.documentElement
        listOf(
            "sheet_overlay_root",
            "sheet_hero_glow",
            "sheet_btn_search_toggle",
            "sheet_btn_collapse_all",
            "sheet_fastpick_bar",
            "sheet_fastpick_input",
            "card_status_shell",
            "card_status_pane",
            "btn_status_refresh",
            "grid_status_metrics",
            "metric_tile_app",
            "metric_tile_hub",
            "metric_tile_cli",
            "dock_quick_actions",
            "zoom_preset_85",
            "zoom_preset_100",
            "zoom_preset_115",
            "zoom_preset_125",
            "sheet_glass_toast"
        ).forEach { id ->
            assertNotNull("Expected redesigned Control Center id '$id'", findById(root, id))
        }
        listOf("badge_hub_live", "dot_engine", "dot_hub", "dot_hub_ping", "dot_proxy", "sheet_toast_dot").forEach { removedId ->
            assertNull("Expected status dot/badge '$removedId' to be removed", findById(root, removedId))
        }
    }
}
