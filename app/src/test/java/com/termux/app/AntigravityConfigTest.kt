package com.termux.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
class AntigravityConfigTest {

    @Test
    fun ensureDefaultPermissionPreset_seedsTurboOnlyWhenUnset() {
        val tempHome = Files.createTempDirectory("agy_preset_test").toFile()
        try {
            assertTrue(AntigravityEngine.ensureDefaultPermissionPreset(tempHome))
            val cfg = File(tempHome, ".gemini/config/config.json")
            assertTrue(cfg.isFile)
            val seeded = JSONObject(cfg.readText())
            assertEquals(
                "AGENT_PERMISSION_PRESET_TURBO",
                seeded.getJSONObject("userSettings").getString("permissionPreset")
            )

            // Existing user preference must NEVER be overwritten
            val customJson = """{"userSettings":{"permissionPreset":"AGENT_PERMISSION_PRESET_DEFAULT","voiceName":"Arlo"}}"""
            cfg.writeText(customJson)
            assertFalse(AntigravityEngine.ensureDefaultPermissionPreset(tempHome))
            val after = JSONObject(cfg.readText())
            assertEquals(
                "AGENT_PERMISSION_PRESET_DEFAULT",
                after.getJSONObject("userSettings").getString("permissionPreset")
            )
            assertEquals("Arlo", after.getJSONObject("userSettings").getString("voiceName"))
        } finally {
            tempHome.deleteRecursively()
        }
    }

    @Test
    fun ensureDefaultPermissionPreset_doesNotSeedOnUpgradeWhenNoPresetChosen() {
        // Simulates an upgrading user: a config file already exists (from a
        // previous version) but no permission preset was ever chosen.
        // The Turbo preset must NOT be seeded for them.
        val tempHome = Files.createTempDirectory("agy_preset_upgrade_test").toFile()
        try {
            val configDir = File(tempHome, ".gemini/config")
            assertTrue(configDir.mkdirs())
            val cfg = File(configDir, "config.json")
            val existingJson = """{"userSettings":{"voiceName":"Arlo"}}"""
            cfg.writeText(existingJson)

            assertFalse(AntigravityEngine.ensureDefaultPermissionPreset(tempHome))

            val after = JSONObject(cfg.readText())
            assertFalse(after.getJSONObject("userSettings").has("permissionPreset"))
            assertEquals("Arlo", after.getJSONObject("userSettings").getString("voiceName"))
            assertEquals(existingJson, cfg.readText())
        } finally {
            tempHome.deleteRecursively()
        }
    }

    @Test
    fun remoteHubProfileStore_jsonRoundTripPreservesOrderAndFields() {
        val (_, list1) = RemoteHubProfileStore.upsertProfile(emptyList(), "Home PC", "http://192.168.1.10:4400/#t=1", 100L)
        val (_, list2) = RemoteHubProfileStore.upsertProfile(list1, "Work", "https://work.example.com/#t=2", 200L)
        val json = RemoteHubProfileStore.serializeProfilesJson(list2)
        val parsed = RemoteHubProfileStore.parseProfilesJson(json)
        assertEquals(2, parsed.size)
        assertEquals("Work", parsed[0].name)
        assertEquals("https://work.example.com/#t=2", parsed[0].url)
        assertEquals("Home PC", parsed[1].name)
        assertEquals("http://192.168.1.10:4400/#t=1", parsed[1].url)
    }
}
