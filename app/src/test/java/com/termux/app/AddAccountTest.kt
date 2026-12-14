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
}
