package com.termux.app

import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AddAccountTest {
    @get:Rule val temp = TemporaryFolder()
    private val home get() = temp.root
    private val saved get() = File(home, ".agy_bridge/accounts")
    private val active get() = File(home, ".gemini/antigravity-cli/antigravity-oauth-token")
    private fun manager(cipher: CredentialCipher? = null) = AntigravityAccountManager(home, saved, cipher)

    private fun signedIn(email: String) {
        active.parentFile!!.mkdirs()
        active.writeText("""{"id_token_email":"$email"}""")
    }

    @Test
    fun failedSaveKeepsPreviousAccountActive() {
        val unavailable = object : CredentialCipher {
            override fun encrypt(plain: ByteArray) = Result.failure<ByteArray>(IllegalStateException("Unavailable"))
            override fun decrypt(data: ByteArray) = Result.failure<ByteArray>(IllegalStateException("Unavailable"))
        }
        val accounts = manager(unavailable)
        signedIn("a@example.test")
        val prepared = runCatching { accounts.prepareForNewAccountLogin() }
        assertEquals("a@example.test", accounts.getActiveEmail())
        assertTrue(prepared.isFailure)
    }

    @Test
    fun unknownIdentityIsNeverDiscarded() {
        signedIn("a@example.test")
        active.writeText("{}")
        val prepared = runCatching { manager().prepareForNewAccountLogin() }
        assertTrue(active.isFile)
        assertTrue(prepared.isFailure)
    }

    @Test
    fun signInAndReconnectDoNotOverlap() {
        val vm = AntigravityHubViewModel()
        vm.markBootstrapComplete()
        assertTrue(vm.tryBeginReconnect())
        assertFalse(vm.tryBeginAccountSwitch())
        vm.finishReconnect(null)
        assertTrue(vm.tryBeginAccountSwitch())
        assertFalse(vm.tryBeginAccountSwitch())
        assertFalse(vm.tryBeginBoot())
        assertFalse(vm.tryBeginReconnect())
        vm.finishAccountSwitch(null)
        assertTrue(vm.tryBeginBoot())
        assertFalse(vm.tryBeginAccountSwitch())
    }

    @Test
    fun earlyHubReadinessWaitsForSignInAndProfilesSurviveColdStart() = runBlocking {
        val accounts = manager()
        val emails = listOf("a@example.test", "b@example.test", "c@example.test")
        for (email in emails + "A@example.test") {
            val ready = CompletableDeferred<Unit>()
            val browser = launch {
                ready.await()
                delay(30)
                signedIn(email)
            }
            val result = AccountAddition(accounts, timeoutMs = 2500, pollMs = 5).run(
                stopHub = {},
                openSignIn = {
                    assertNull(accounts.getActiveEmail())
                    ready.complete(Unit)
                    "local"
                },
                onSaving = { assertEquals(email, accounts.getActiveEmail()) },
                recover = { fail("Unexpected rollback") }
            )!!
            browser.join()
            assertEquals(email, result.profile.email)
            assertEquals(email == "A@example.test", result.alreadySaved)
        }

        val cold = manager()
        val profiles = cold.listAccounts(refreshActive = false)
        assertEquals(3, profiles.size)
        assertEquals(emails.toSet(), profiles.map { it.email.lowercase() }.toSet())
        assertEquals("a@example.test", profiles.single { it.isActive }.email.lowercase())
        for (profile in profiles) {
            assertNotNull(cold.switchToAccount(profile.id))
            assertEquals(profile.id, cold.listAccounts(false).single { it.isActive }.id)
        }
    }

    @Test
    fun timeoutRestoresPreviousAccountBeforeRestart() = runBlocking {
        signedIn("a@example.test")
        var restarted = false
        val result = AccountAddition(manager(), timeoutMs = 60, pollMs = 5).run(
            stopHub = {},
            openSignIn = { "local" },
            onSaving = { fail("No sign-in") },
            recover = {
                assertTrue(it)
                assertEquals("a@example.test", manager().getActiveEmail())
                restarted = true
            }
        )
        assertNull(result)
        assertTrue(restarted)
    }

    @Test
    fun cancellationDoesNotCaptureAPartialSignIn() = runBlocking {
        signedIn("a@example.test")
        val waiting = CompletableDeferred<Unit>()
        var restarted = false
        val operation = launch {
            AccountAddition(manager()).run(
                stopHub = {},
                openSignIn = {
                    signedIn("partial@example.test")
                    waiting.complete(Unit)
                    delay(5_000)
                    "local"
                },
                onSaving = { fail("Cancelled") },
                recover = { restarted = it }
            )
        }
        waiting.await()
        operation.cancelAndJoin()
        assertTrue(restarted)
        val saved = manager().listAccounts(false).single()
        assertTrue(saved.isActive)
        assertEquals("a@example.test", saved.email)
    }

    @Test
    fun failedSecondSaveRollsBack() = runBlocking {
        signedIn("a@example.test")
        var restarted = false
        val result = runCatching {
            AccountAddition(manager()).run(
                stopHub = {},
                openSignIn = {
                    signedIn("b@example.test")
                    File(saved, AntigravityAccountManager.accountIdForEmail("b@example.test")).writeText("blocked")
                    "local"
                },
                onSaving = {},
                recover = { restarted = it }
            )
        }
        assertTrue(result.isFailure)
        assertTrue(restarted)
        assertEquals("a@example.test", manager().listAccounts(false).single { it.isActive }.email)
    }

    @Test
    fun hubFailureReturnsToTheSavedProfile() = runBlocking {
        signedIn("a@example.test")
        var stopped = 0
        val added = AccountAddition(manager()).run(
            stopHub = { stopped++ },
            openSignIn = { null },
            onSaving = { fail("Hub failed to open") },
            recover = { assertTrue(it) }
        )
        assertNull(added)
        assertEquals(2, stopped)
        assertEquals("a@example.test", manager().getActiveEmail())
    }

    @Test
    fun resilientCipherFallsBackWhenPrimaryKeystoreFails() {
        val brokenPrimary = object : CredentialCipher {
            override fun encrypt(plain: ByteArray) = Result.failure<ByteArray>(IllegalStateException("Keystore HAL broken"))
            override fun decrypt(data: ByteArray) = Result.failure<ByteArray>(IllegalStateException("Keystore HAL broken"))
        }
        val keyDir = temp.newFolder("fallback_keys")
        val cipher = ResilientCredentialCipher(keyDir, primary = brokenPrimary)
        val accounts = manager(cipher)
        signedIn("rom@example.test")

        val profile = accounts.captureActiveAccount()
        assertNotNull(profile)
        assertEquals("rom@example.test", profile!!.email)

        // Survives preparing a new login and restoring the previous account
        val prepared = accounts.prepareForNewAccountLogin()
        assertEquals("rom@example.test", prepared?.email)
        assertNull(accounts.getActiveEmail())

        val restored = accounts.restoreSavedAccount(prepared!!.id)
        assertNotNull(restored)
        assertEquals("rom@example.test", accounts.getActiveEmail())
    }

    @Test
    fun orphanedUserScopeDoesNotBlockAddAccount() {
        val scope = File(home, ".config/antigravity/credential-user-scope")
        scope.parentFile!!.mkdirs()
        scope.writeText("stale-scope")

        val prepared = manager().prepareForNewAccountLogin()
        assertNull(prepared)
        assertFalse(scope.exists())
    }

    @Test
    fun portableExportAndImportMigratesAccountsAcrossDifferentCiphers() {
        val keyDirOld = temp.newFolder("old_rom_keys")
        val keyDirNew = temp.newFolder("new_rom_keys")
        val failingPrimary = object : CredentialCipher {
            override fun encrypt(plain: ByteArray) = Result.failure<ByteArray>(IllegalStateException("Old/New ROM"))
            override fun decrypt(data: ByteArray) = Result.failure<ByteArray>(IllegalStateException("Old/New ROM"))
        }
        val oldCipher = ResilientCredentialCipher(keyDirOld, primary = failingPrimary)
        val newCipher = ResilientCredentialCipher(keyDirNew, primary = failingPrimary)

        val oldManager = manager(oldCipher)
        signedIn("one@example.test")
        assertNotNull(oldManager.captureActiveAccount())
        oldManager.prepareForNewAccountLogin()
        signedIn("two@example.test")
        assertNotNull(oldManager.captureActiveAccount())

        val portableDir = temp.newFolder("portable_export")
        assertEquals(2, oldManager.exportPortableAccounts(portableDir))

        // Simulate fresh ROM with empty accountsRoot and a different cipher key
        val newSaved = temp.newFolder("new_accounts")
        val newManager = AntigravityAccountManager(home, newSaved, newCipher)
        assertEquals(2, newManager.importPortableAccounts(portableDir))

        val imported = newManager.listAccounts(refreshActive = false)
        assertEquals(setOf("one@example.test", "two@example.test"), imported.map { it.email }.toSet())
        val firstId = imported.first { it.email == "one@example.test" }.id
        assertNotNull(newManager.switchToAccount(firstId))
        assertEquals("one@example.test", newManager.getActiveEmail())
    }

    @Test
    fun reconcileSelfHealsActiveAccountAndPrunesUnreadableSnapshots() {
        val failingPrimary = object : CredentialCipher {
            override fun encrypt(plain: ByteArray) = Result.failure<ByteArray>(IllegalStateException("Old ROM"))
            override fun decrypt(data: ByteArray) = Result.failure<ByteArray>(IllegalStateException("Old ROM"))
        }
        val oldCipher = ResilientCredentialCipher(temp.newFolder("old_keys"), primary = failingPrimary)
        val newCipher = ResilientCredentialCipher(temp.newFolder("new_keys"), primary = failingPrimary)

        val oldManager = manager(oldCipher)
        signedIn("inactive@example.test")
        assertNotNull(oldManager.captureActiveAccount())
        oldManager.prepareForNewAccountLogin()
        signedIn("active@example.test")
        assertNotNull(oldManager.captureActiveAccount())

        // Switch to new ROM cipher (old snapshots cannot be decrypted)
        val newManager = manager(newCipher)
        assertTrue(newManager.reconcileAccountsAfterUpdateOrRestore() >= 2)

        val remaining = newManager.listAccounts(refreshActive = false)
        assertEquals(1, remaining.size)
        assertEquals("active@example.test", remaining.single().email)
        assertTrue(remaining.single().isActive)
    }

    @Test
    fun emailExtractionSupportsJwtIdTokenFallback() {
        active.parentFile!!.mkdirs()
        // Base64URL({"email":"jwt.user@example.test"}) = eyJlbWFpbCI6Imp3dC51c2VyQGV4YW1wbGUudGVzdCJ9
        active.writeText("""{"id_token":"eyJhbGciOiJub25lIn0.eyJlbWFpbCI6Imp3dC51c2VyQGV4YW1wbGUudGVzdCJ9.sig"}""")
        val accounts = manager()
        assertEquals("jwt.user@example.test", accounts.getActiveEmail())
        val captured = accounts.captureActiveAccount()
        assertNotNull(captured)
        assertEquals("jwt.user@example.test", captured!!.email)
    }

    @Test
    fun oauthCredsAndGoogleAccountsJsonAreDetectedSavedAndCleared() {
        val oauthCreds = File(home, ".gemini/oauth_creds.json")
        val googleAccounts = File(home, ".gemini/google_accounts.json")
        oauthCreds.parentFile!!.mkdirs()
        oauthCreds.writeText("""{"access_token":"tok1234567890123456","refresh_token":"1//0refreshTokenAlpha"}""")
        googleAccounts.writeText("""{"active":"oauth.user@example.test","old":[]}""")

        val accounts = manager()
        assertEquals("oauth.user@example.test", accounts.getActiveEmail())
        val listed = accounts.listAccounts(refreshActive = true)
        assertEquals(1, listed.size)
        assertEquals("oauth.user@example.test", listed.single().email)
        assertTrue(listed.single().isActive)

        val prepared = accounts.prepareForNewAccountLogin()
        assertEquals("oauth.user@example.test", prepared?.email)
        assertFalse(oauthCreds.exists())
        assertFalse(googleAccounts.exists())
        assertNull(accounts.getActiveEmail())

        val restored = accounts.restoreSavedAccount(prepared!!.id)
        assertNotNull(restored)
        assertTrue(oauthCreds.isFile)
        assertTrue(googleAccounts.isFile)
        assertEquals("oauth.user@example.test", accounts.getActiveEmail())
    }

    @Test
    fun silentRefreshWithoutIdTokenMatchesSavedRefreshToken() {
        active.parentFile!!.mkdirs()
        active.writeText("""{"id_token_email":"refreshed@example.test","refresh_token":"1//0sharedRefreshTokenXYZ"}""")
        val accounts = manager()
        assertNotNull(accounts.captureActiveAccount())

        // Simulate hourly token refresh where id_token and id_token_email are omitted
        active.writeText("""{"access_token":"new_tok_1234567890","refresh_token":"1//0sharedRefreshTokenXYZ"}""")
        assertEquals("refreshed@example.test", accounts.getActiveEmail())
        val prepared = accounts.prepareForNewAccountLogin()
        assertEquals("refreshed@example.test", prepared?.email)
        assertFalse(active.exists())
    }

    @Test
    fun extraDiscoveredTokenFileIsCapturedClearedAndRestored() {
        val extra = File(home, ".gemini/antigravity/session_oauth.json")
        extra.parentFile!!.mkdirs()
        extra.writeText("""{"email":"extra.path@example.test","refresh_token":"1//0extraRefreshToken999"}""")

        val accounts = manager()
        assertEquals("extra.path@example.test", accounts.getActiveEmail())
        val prepared = accounts.prepareForNewAccountLogin()
        assertEquals("extra.path@example.test", prepared?.email)
        assertFalse(extra.exists())

        val restored = accounts.restoreSavedAccount(prepared!!.id)
        assertNotNull(restored)
        assertTrue(extra.isFile)
        assertEquals("extra.path@example.test", accounts.getActiveEmail())
    }
}
