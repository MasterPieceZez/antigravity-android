package com.termux.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Hub readiness only means the sign-in page can open. Wait for a saved profile too. */
internal class AccountAddition(
    private val accounts: AntigravityAccountManager,
    private val timeoutMs: Long = 180_000,
    private val pollMs: Long = 350
) {
    data class Added(val profile: AccountProfile, val alreadySaved: Boolean, val url: String)

    suspend fun run(
        stopHub: suspend () -> Unit,
        openSignIn: suspend () -> String?,
        onSaving: () -> Unit,
        recover: suspend (restored: Boolean) -> Unit
    ): Added? {
        var previous: AccountProfile? = null
        var committed = false
        try {
            stopHub()
            val savedIds = withContext(Dispatchers.IO) {
                // Assign before returning to Main. Cancellation at the dispatcher boundary
                // must still leave the rollback path with the previous profile.
                previous = accounts.prepareForNewAccountLogin()
                accounts.listAccounts(refreshActive = false).map { it.id }.toSet()
            }
            val url = openSignIn() ?: return null
            withTimeoutOrNull(timeoutMs) {
                while (withContext(Dispatchers.IO) { accounts.getActiveEmail() } == null) delay(pollMs)
                true
            } ?: return null

            onSaving()
            return withContext(Dispatchers.IO) {
                val profile = checkNotNull(accounts.captureActiveAccount())
                val saved = accounts.listAccounts(refreshActive = false)
                check(saved.singleOrNull { it.isActive }?.id == profile.id)
                check(saved.map { it.id }.containsAll(savedIds))
                committed = true
                Added(profile, profile.id in savedIds, url)
            }
        } finally {
            if (!committed) withContext(NonCancellable) {
                val restored = runCatching {
                    previous?.let { old ->
                        stopHub()
                        withContext(Dispatchers.IO) {
                            accounts.restoreSavedAccount(old.id) != null &&
                                accounts.getActiveEmail().equals(old.email, ignoreCase = true)
                        }
                    } ?: true
                }.getOrDefault(false)
                recover(restored)
            }
        }
    }
}
