package com.termux.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AntigravityV121Test {

    @Test
    fun normalizeCustomHubUrl_acceptsValidHttpHttpsAndBareHostPort() {
        assertEquals("http://192.168.1.50:4400", AntigravityEngine.normalizeCustomHubUrl("192.168.1.50:4400"))
        assertEquals("https://hub.example.com", AntigravityEngine.normalizeCustomHubUrl("  https://hub.example.com  "))
        assertEquals("http://localhost:8080/#t=abc", AntigravityEngine.normalizeCustomHubUrl("http://localhost:8080/#t=abc"))
    }

    @Test
    fun normalizeCustomHubUrl_rejectsBlankAndUnsafeSchemes() {
        assertNull(AntigravityEngine.normalizeCustomHubUrl(""))
        assertNull(AntigravityEngine.normalizeCustomHubUrl("   "))
        assertNull(AntigravityEngine.normalizeCustomHubUrl("javascript:alert(1)"))
        assertNull(AntigravityEngine.normalizeCustomHubUrl("file:///etc/passwd"))
        assertNull(AntigravityEngine.normalizeCustomHubUrl("http://example.com:99999"))
    }

    @Test
    fun extractOrigin_stripsPathsFragmentsAndDefaultPorts() {
        assertEquals("https://hub.example.com", AntigravityEngine.extractOrigin("https://hub.example.com:443/chat#t=123"))
        assertEquals("http://192.168.1.50:4400", AntigravityEngine.extractOrigin("http://192.168.1.50:4400/#t=xyz"))
        assertEquals("http://example.com", AntigravityEngine.extractOrigin("http://example.com:80/foo"))
        assertNull(AntigravityEngine.extractOrigin("ftp://example.com"))
    }

    @Test
    fun jsBridge_includesStreamResumeGuard() {
        assertTrue(AntigravityJsBridge.AGENT_BRIDGE_JS.contains("__agyNotifyHostResume"))
        assertTrue(AntigravityJsBridge.AGENT_BRIDGE_JS.contains("visibilitychange"))
    }

    @Test
    fun shizukuHelper_buildsValidSilentInstallCommand() {
        assertEquals("pm install -r -S 12345678", ShizukuHelper.buildSilentInstallShellCommand(12345678L))
    }

    @Test(expected = IllegalArgumentException::class)
    fun shizukuHelper_rejectsZeroSizeApk() {
        ShizukuHelper.buildSilentInstallShellCommand(0L)
    }

    @Test
    fun isTrustedHubUri_keepsLocalhostDefaultTrusted() {
        assertTrue(AntigravityFileHelper.isTrustedHubUri("http://localhost:4400/#t=abc"))
        assertTrue(AntigravityFileHelper.isTrustedHubUri("http://127.0.0.1:4400/"))
        assertFalse(AntigravityFileHelper.isTrustedHubUri("https://evil.example.com/"))
    }

    @Test
    fun isRemoteControlUrl_acceptsValidHttpsAndRejectsHttpOrSpoofed() {
        assertTrue(AntigravityEngine.isRemoteControlUrl(AntigravityEngine.REMOTE_CONTROL_URL))
        assertTrue(AntigravityEngine.isRemoteControlUrl("https://antigravity.google.com/session/123"))
        assertTrue(AntigravityEngine.isRemoteControlUrl("https://sub.antigravity.google.com/"))
        assertTrue(AntigravityEngine.isRemoteControlUrl("https://antigravity.google/"))
        assertTrue(AntigravityEngine.isRemoteControlUrl("https://remote.antigravity.google/app"))

        assertFalse(AntigravityEngine.isRemoteControlUrl("http://antigravity.google.com/"))
        assertFalse(AntigravityEngine.isRemoteControlUrl("http://antigravity.google/"))
        assertFalse(AntigravityEngine.isRemoteControlUrl("https://antigravity.google.com.evil.com/"))
        assertFalse(AntigravityEngine.isRemoteControlUrl("https://evilantigravity.google.com/"))
        assertFalse(AntigravityEngine.isRemoteControlUrl("https://antigravity.google.com@evil.com/"))
        assertFalse(AntigravityEngine.isRemoteControlUrl("javascript:alert(1)"))
        assertFalse(AntigravityEngine.isRemoteControlUrl(""))
        assertFalse(AntigravityEngine.isRemoteControlUrl(null))
    }

    @Test
    fun isGoogleAuthWebViewUrl_acceptsAllowlistedHttpsAndRejectsHttpOrSpoofed() {
        assertTrue(AntigravityEngine.isGoogleAuthWebViewUrl("https://accounts.google.com/o/oauth2/v2/auth"))
        assertTrue(AntigravityEngine.isGoogleAuthWebViewUrl("https://accounts.youtube.com/accounts/SetSID"))
        assertTrue(AntigravityEngine.isGoogleAuthWebViewUrl("https://myaccount.google.com/"))
        assertTrue(AntigravityEngine.isGoogleAuthWebViewUrl("https://gds.google.com/web/chip"))
        assertTrue(AntigravityEngine.isGoogleAuthWebViewUrl("https://ogs.google.com/widget/app"))
        assertTrue(AntigravityEngine.isGoogleAuthWebViewUrl("https://antigravity.google.com/"))
        assertTrue(AntigravityEngine.isGoogleAuthWebViewUrl("https://remote.antigravity.google/"))

        assertFalse(AntigravityEngine.isGoogleAuthWebViewUrl("http://accounts.google.com/"))
        assertFalse(AntigravityEngine.isGoogleAuthWebViewUrl("https://accounts.google.com.evil.com/"))
        assertFalse(AntigravityEngine.isGoogleAuthWebViewUrl("https://sub.accounts.google.com/"))
        assertFalse(AntigravityEngine.isGoogleAuthWebViewUrl("https://accounts.google.com@evil.com/"))
        assertFalse(AntigravityEngine.isGoogleAuthWebViewUrl("https://evil.example.com/"))
        assertFalse(AntigravityEngine.isGoogleAuthWebViewUrl("https://google.com/"))
        assertFalse(AntigravityEngine.isGoogleAuthWebViewUrl(""))
        assertFalse(AntigravityEngine.isGoogleAuthWebViewUrl(null))
    }

    @Test
    fun hasHubAuthToken_detectsBootstrapTokenFragment() {
        assertTrue(AntigravityEngine.hasHubAuthToken("http://192.168.1.10:4400/#t=abc123"))
        assertTrue(AntigravityEngine.hasHubAuthToken("https://hub.example.com/#foo=1&t=deadbeef"))
        assertFalse(AntigravityEngine.hasHubAuthToken("http://192.168.1.10:4400/"))
        assertFalse(AntigravityEngine.hasHubAuthToken("http://192.168.1.10:4400/#t="))
        assertFalse(AntigravityEngine.hasHubAuthToken("http://192.168.1.10:4400/#other=abc"))
        assertFalse(AntigravityEngine.hasHubAuthToken(""))
        assertFalse(AntigravityEngine.hasHubAuthToken(null))
    }
}
