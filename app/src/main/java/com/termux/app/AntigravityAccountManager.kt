package com.termux.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.os.Looper
import android.system.Os
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class AccountProfile(
    val id: String,
    val email: String,
    val addedAt: Long,
    val lastUsedAt: Long,
    val quotaExhaustedAt: Long = 0L,
    val cooldownUntil: Long = 0L,
    val isActive: Boolean = false,
    val nickname: String = ""
) {
    fun isInCooldown(now: Long = System.currentTimeMillis()): Boolean =
        cooldownUntil > now

    fun remainingCooldownMinutes(now: Long = System.currentTimeMillis()): Int {
        val rem = (cooldownUntil - now).coerceAtLeast(0L)
        return if (rem <= 0L) 0 else ((rem + 59_999L) / 60_000L).toInt()
    }

    fun displayTitle(): String =
        if (nickname.isNotBlank()) "$nickname · $email" else email
}

/**
 * Manages multiple Antigravity Google OAuth accounts for instant switching
 * and automatic failover when an account's quota is exhausted.
 */
interface CredentialCipher {
    fun encrypt(plain: ByteArray): Result<ByteArray>
    fun decrypt(data: ByteArray): Result<ByteArray>
}

/**
 * Encrypts saved multi-account OAuth snapshots with an Android Keystore AES-256-GCM key
 * so shell processes sharing the app UID cannot read inactive account credentials in plaintext.
 * Transparently reads legacy unencrypted snapshots for seamless upgrades.
 */
class AndroidKeystoreCredentialCipher(
    private val keyAlias: String = "agy_account_snapshot_v1"
) : CredentialCipher {
    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    override fun encrypt(plain: ByteArray): Result<ByteArray> {
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ct = cipher.doFinal(plain)
            val out = ByteArray(MAGIC.size + 1 + iv.size + ct.size)
            System.arraycopy(MAGIC, 0, out, 0, MAGIC.size)
            out[MAGIC.size] = iv.size.toByte()
            System.arraycopy(iv, 0, out, MAGIC.size + 1, iv.size)
            System.arraycopy(ct, 0, out, MAGIC.size + 1 + iv.size, ct.size)
            out
        }
    }

    override fun decrypt(data: ByteArray): Result<ByteArray> {
        if (data.size <= MAGIC.size + 2) return Result.success(data)
        for (i in MAGIC.indices) {
            if (data[i] != MAGIC[i]) return Result.success(data) // Legacy plaintext snapshot
        }
        return runCatching {
            val ivLen = data[MAGIC.size].toInt() and 0xFF
            if (ivLen < 12 || data.size <= MAGIC.size + 1 + ivLen) {
                throw IllegalArgumentException("Corrupted encrypted credential header")
            }
            val iv = data.copyOfRange(MAGIC.size + 1, MAGIC.size + 1 + ivLen)
            val ct = data.copyOfRange(MAGIC.size + 1 + ivLen, data.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            cipher.doFinal(ct)
        }
    }

    internal fun resetKey() {
        runCatching {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias(keyAlias)) ks.deleteEntry(keyAlias)
        }
    }

    companion object {
        private val MAGIC = byteArrayOf(
            'A'.code.toByte(), 'G'.code.toByte(), 'Y'.code.toByte(), 'E'.code.toByte(),
            'N'.code.toByte(), 'C'.code.toByte(), '1'.code.toByte(), 0
        )
    }
}

/**
 * Wraps [AndroidKeystoreCredentialCipher] with automatic corrupted-alias recovery and an
 * app-private AES-256-GCM fallback key in [fallbackKeyDir] (outside Termux HOME, 0600) so
 * custom ROMs with broken or unreliable Keymaster/Keymint HALs do not silently break
 * account snapshots or '+ Add Account'.
 */
class ResilientCredentialCipher(
    private val fallbackKeyDir: File,
    keyAlias: String = "agy_account_snapshot_v1",
    private val primary: CredentialCipher = AndroidKeystoreCredentialCipher(keyAlias)
) : CredentialCipher {
    private val fallbackKeyFile: File
        get() = File(fallbackKeyDir, FALLBACK_KEY_FILE)

    private fun getOrCreateFallbackKey(): SecretKey = synchronized(FALLBACK_KEY_LOCK) {
        val file = fallbackKeyFile
        if (file.isFile) {
            val existing = file.readBytes()
            if (existing.size == 32) {
                return SecretKeySpec(existing, "AES")
            }
        }
        fallbackKeyDir.mkdirs()
        runCatching { Os.chmod(fallbackKeyDir.absolutePath, 0b111000000) } // 0700
        val keyBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val tmp = File(fallbackKeyDir, "$FALLBACK_KEY_FILE.tmp")
        tmp.writeBytes(ByteArray(0))
        runCatching { Os.chmod(tmp.absolutePath, 0b110000000) } // 0600
        tmp.writeBytes(keyBytes)
        runCatching { Os.chmod(tmp.absolutePath, 0b110000000) } // 0600
        if (!tmp.renameTo(file)) {
            file.writeBytes(keyBytes)
            runCatching { Os.chmod(file.absolutePath, 0b110000000) }
            tmp.delete()
        }
        SecretKeySpec(keyBytes, "AES")
    }

    private fun encryptWithFallback(plain: ByteArray): Result<ByteArray> = runCatching {
        val key = getOrCreateFallbackKey()
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(plain)
        val out = ByteArray(FALLBACK_MAGIC.size + 1 + iv.size + ct.size)
        System.arraycopy(FALLBACK_MAGIC, 0, out, 0, FALLBACK_MAGIC.size)
        out[FALLBACK_MAGIC.size] = iv.size.toByte()
        System.arraycopy(iv, 0, out, FALLBACK_MAGIC.size + 1, iv.size)
        System.arraycopy(ct, 0, out, FALLBACK_MAGIC.size + 1 + iv.size, ct.size)
        out
    }

    private fun decryptWithFallback(data: ByteArray): Result<ByteArray> = runCatching {
        val ivLen = data[FALLBACK_MAGIC.size].toInt() and 0xFF
        if (ivLen < 12 || data.size <= FALLBACK_MAGIC.size + 1 + ivLen) {
            throw IllegalArgumentException("Corrupted fallback credential header")
        }
        val file = fallbackKeyFile
        if (!file.isFile) {
            throw IllegalStateException("Fallback credential key not found")
        }
        val keyBytes = file.readBytes()
        if (keyBytes.size != 32) {
            throw IllegalStateException("Corrupted fallback credential key")
        }
        val iv = data.copyOfRange(FALLBACK_MAGIC.size + 1, FALLBACK_MAGIC.size + 1 + ivLen)
        val ct = data.copyOfRange(FALLBACK_MAGIC.size + 1 + ivLen, data.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyBytes, "AES"), GCMParameterSpec(128, iv))
        cipher.doFinal(ct)
    }

    override fun encrypt(plain: ByteArray): Result<ByteArray> {
        val first = primary.encrypt(plain)
        if (first.isSuccess) return first
        if (primary is AndroidKeystoreCredentialCipher) {
            primary.resetKey()
            val retry = primary.encrypt(plain)
            if (retry.isSuccess) return retry
        }
        return encryptWithFallback(plain)
    }

    override fun decrypt(data: ByteArray): Result<ByteArray> {
        if (hasMagic(data, FALLBACK_MAGIC)) {
            return decryptWithFallback(data)
        }
        return primary.decrypt(data)
    }

    companion object {
        private val FALLBACK_KEY_LOCK = Any()
        private const val FALLBACK_KEY_FILE = "agy_account_fallback.key"
        internal val FALLBACK_MAGIC = byteArrayOf(
            'A'.code.toByte(), 'G'.code.toByte(), 'Y'.code.toByte(), 'E'.code.toByte(),
            'N'.code.toByte(), 'C'.code.toByte(), '2'.code.toByte(), 0
        )

        private fun hasMagic(data: ByteArray, magic: ByteArray): Boolean {
            if (data.size <= magic.size + 2) return false
            for (i in magic.indices) {
                if (data[i] != magic[i]) return false
            }
            return true
        }
    }
}

class AntigravityAccountManager(
    private val homeDir: File = File(AntigravityEngine.HOME_DIR),
    private val accountsRoot: File = File(AntigravityEngine.BRIDGE_DIR, "accounts"),
    private val cipher: CredentialCipher? = null
) {
    private val lock = Any()

    private val primaryTokenFile: File
        get() = File(homeDir, ".gemini/antigravity-cli/antigravity-oauth-token")

    private val jetskiTokenFile: File
        get() = File(homeDir, ".gemini/jetski-standalone-oauth-token")

    private val oauthCredsFile: File
        get() = File(homeDir, ".gemini/oauth_creds.json")

    private val googleAccountsFile: File
        get() = File(homeDir, ".gemini/google_accounts.json")

    private val userScopeFile: File
        get() = File(homeDir, ".config/antigravity/credential-user-scope")

    private val standardCredentialFiles: List<File>
        get() = listOf(primaryTokenFile, jetskiTokenFile, oauthCredsFile, googleAccountsFile, userScopeFile)

    fun isAutoSwitchEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(KEY_AUTO_SWITCH_QUOTA, true)
    }

    fun setAutoSwitchEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_SWITCH_QUOTA, enabled)
            .apply()
    }

    fun getActiveEmail(): String? {
        return readEmailFromTokenFile(primaryTokenFile)
            ?: readEmailFromTokenFile(jetskiTokenFile)
            ?: readEmailFromTokenFile(oauthCredsFile)
            ?: readEmailFromGoogleAccountsFile(googleAccountsFile)
            ?: discoverExtraTokenFiles().firstNotNullOfOrNull { readEmailFromTokenFile(it) }
            ?: readEmailFromUserScopeFile(userScopeFile)
            ?: matchActiveRefreshTokenToSavedAccount()
            ?: fetchEmailFromGoogleUserInfo()
    }

    /**
     * Captures the currently signed-in account's OAuth token files into its snapshot directory.
     * Returns the captured AccountProfile, or null if no active account is signed in.
     */
    fun captureActiveAccount(): AccountProfile? = synchronized(lock) {
        captureActiveAccountLockedIfPresent(markUsed = true)
    }

    fun listAccounts(refreshActive: Boolean = true): List<AccountProfile> = synchronized(lock) {
        if (refreshActive) captureActiveAccountLockedIfPresent()
        val activeEmail = getActiveEmail()?.lowercase()
        val dirs = accountsRoot.listFiles()?.filter { it.isDirectory } ?: return emptyList()
        val list = ArrayList<AccountProfile>(dirs.size)
        for (dir in dirs) {
            val meta = readMeta(dir, dir.name, null) ?: continue
            if (!hasSnapshotCredentials(dir)) continue
            val isAct = activeEmail != null && meta.email.equals(activeEmail, ignoreCase = true)
            list.add(meta.copy(isActive = isAct))
        }
        return list.sortedWith(
            compareByDescending<AccountProfile> { it.isActive }
                .thenByDescending { it.lastUsedAt }
                .thenBy { it.email.lowercase() }
        )
    }

    /**
     * Instantly switches active credentials to the target account.
     * Caller should restart Antigravity Hub and reload the WebView afterward.
     */
    fun switchToAccount(accountId: String, clearCooldown: Boolean = true): AccountProfile? = synchronized(lock) {
        if (hasActiveFiles() && captureActiveAccountLockedIfPresent() == null) return null
        restoreSavedAccount(accountId, clearCooldown)
    }

    // Rollback must not save the incomplete sign-in over an existing profile.
    internal fun restoreSavedAccount(accountId: String, clearCooldown: Boolean = false): AccountProfile? = synchronized(lock) {
        val targetDir = File(accountsRoot, accountId)
        if (!targetDir.isDirectory) return null
        val targetMeta = readMeta(targetDir, accountId, null) ?: return null

        val snapPrimary = File(targetDir, FILE_PRIMARY_TOKEN)
        val snapJetski = File(targetDir, FILE_JETSKI_TOKEN)
        val snapOauthCreds = File(targetDir, FILE_OAUTH_CREDS)
        val snapGoogleAccounts = File(targetDir, FILE_GOOGLE_ACCOUNTS)
        val snapScope = File(targetDir, FILE_USER_SCOPE)
        val extraEntries = readDecryptedExtraCredentials(File(targetDir, DIR_EXTRA_CREDS)) ?: return null
        if (!snapPrimary.isFile && !snapJetski.isFile && !snapOauthCreds.isFile && extraEntries.isEmpty()) return null

        // Decrypt all present snapshot files into memory first so a Keystore failure
        // never corrupts or partially overwrites the currently active OAuth files.
        val decPrimary = readDecryptedCredential(snapPrimary) ?: return null
        val decJetski = readDecryptedCredential(snapJetski) ?: return null
        val decOauthCreds = readDecryptedCredential(snapOauthCreds) ?: return null
        val decGoogleAccounts = readDecryptedCredential(snapGoogleAccounts) ?: return null
        val decScope = readDecryptedCredential(snapScope) ?: return null

        // Remove any previously discovered extra token files that do not belong to the target snapshot.
        for (extraFile in discoverExtraTokenFiles()) {
            runCatching { extraFile.delete() }
        }

        applyDecryptedCredential(decPrimary, primaryTokenFile)
        applyDecryptedCredential(decJetski, jetskiTokenFile)
        applyDecryptedCredential(decOauthCreds, oauthCredsFile)
        applyDecryptedCredential(decGoogleAccounts, googleAccountsFile)
        applyDecryptedCredential(decScope, userScopeFile)
        for ((relPath, bytes) in extraEntries) {
            val targetFile = resolveSafeHomeChild(relPath) ?: continue
            atomicWriteBytes(targetFile, bytes)
        }

        val now = System.currentTimeMillis()
        val updated = targetMeta.copy(
            lastUsedAt = now,
            quotaExhaustedAt = if (clearCooldown) 0L else targetMeta.quotaExhaustedAt,
            cooldownUntil = if (clearCooldown) 0L else targetMeta.cooldownUntil,
            isActive = true
        )
        writeMeta(targetDir, updated)
        return updated
    }

    private fun hasActiveFiles(): Boolean =
        primaryTokenFile.exists() ||
            jetskiTokenFile.exists() ||
            oauthCredsFile.exists() ||
            googleAccountsFile.exists() ||
            userScopeFile.exists() ||
            discoverExtraTokenFiles().isNotEmpty()

    private fun hasActiveTokenFiles(): Boolean =
        primaryTokenFile.isFile ||
            jetskiTokenFile.isFile ||
            oauthCredsFile.isFile ||
            discoverExtraTokenFiles().isNotEmpty()

    private fun hasSnapshotCredentials(dir: File): Boolean {
        if (File(dir, FILE_PRIMARY_TOKEN).isFile ||
            File(dir, FILE_JETSKI_TOKEN).isFile ||
            File(dir, FILE_OAUTH_CREDS).isFile
        ) {
            return true
        }
        val extraDir = File(dir, DIR_EXTRA_CREDS)
        return extraDir.isDirectory && (extraDir.listFiles()?.any { it.isFile } == true)
    }

    /** Null means first sign-in. Failure to preserve an existing account aborts the operation. */
    fun prepareForNewAccountLogin(): AccountProfile? = synchronized(lock) {
        if (!hasActiveTokenFiles()) {
            if (userScopeFile.exists()) {
                runCatching { userScopeFile.delete() }
            }
            if (googleAccountsFile.exists()) {
                runCatching { googleAccountsFile.delete() }
            }
            return null
        }
        val saved = checkNotNull(captureActiveAccountLockedIfPresent()) { "Cannot save the current account" }
        check(listAccounts(refreshActive = false).any { it.id == saved.id && it.isActive }) {
            "Current profile was not saved"
        }
        val filesToClear = ArrayList<File>(standardCredentialFiles.size + 4)
        filesToClear.addAll(standardCredentialFiles)
        filesToClear.addAll(discoverExtraTokenFiles())
        try {
            for (file in filesToClear) {
                check(!file.exists() || file.delete()) { "Cannot prepare a new sign-in" }
            }
        } catch (e: Exception) {
            restoreSavedAccount(saved.id)
            throw e
        }
        saved
    }

    fun removeAccount(accountId: String): Boolean = synchronized(lock) {
        val activeEmail = getActiveEmail()?.lowercase()
        val targetDir = File(accountsRoot, accountId)
        if (!targetDir.isDirectory) return false
        val meta = readMeta(targetDir, accountId, null)
        if (meta != null && activeEmail != null && meta.email.equals(activeEmail, ignoreCase = true)) {
            return false
        }
        return targetDir.deleteRecursively()
    }

    /**
     * Exports all readable saved accounts (plus the active account) as plaintext portable
     * snapshots into [exportDir] so they can be archived in an opt-in private backup and
     * re-encrypted under a new device/ROM's Keystore on restore.
     */
    fun exportPortableAccounts(exportDir: File): Int = synchronized(lock) {
        captureActiveAccountLockedIfPresent()
        val dirs = accountsRoot.listFiles()?.filter { it.isDirectory } ?: return 0
        var exported = 0
        for (dir in dirs) {
            val decPrimary = readDecryptedCredential(File(dir, FILE_PRIMARY_TOKEN)) ?: continue
            val decJetski = readDecryptedCredential(File(dir, FILE_JETSKI_TOKEN)) ?: continue
            val decOauthCreds = readDecryptedCredential(File(dir, FILE_OAUTH_CREDS)) ?: continue
            val decGoogleAccounts = readDecryptedCredential(File(dir, FILE_GOOGLE_ACCOUNTS)) ?: continue
            val decScope = readDecryptedCredential(File(dir, FILE_USER_SCOPE)) ?: continue
            val decExtras = readDecryptedExtraCredentials(File(dir, DIR_EXTRA_CREDS)) ?: continue
            if (decPrimary is DecryptedCredential.Absent &&
                decJetski is DecryptedCredential.Absent &&
                decOauthCreds is DecryptedCredential.Absent &&
                decExtras.isEmpty()
            ) {
                continue
            }
            val meta = readMeta(dir, dir.name, null) ?: continue
            val outDir = File(exportDir, dir.name)
            ensureSecureDir(exportDir)
            ensureSecureDir(outDir)
            if (decPrimary is DecryptedCredential.Present) {
                atomicWriteBytes(File(outDir, FILE_PRIMARY_TOKEN), decPrimary.bytes)
            }
            if (decJetski is DecryptedCredential.Present) {
                atomicWriteBytes(File(outDir, FILE_JETSKI_TOKEN), decJetski.bytes)
            }
            if (decOauthCreds is DecryptedCredential.Present) {
                atomicWriteBytes(File(outDir, FILE_OAUTH_CREDS), decOauthCreds.bytes)
            }
            if (decGoogleAccounts is DecryptedCredential.Present) {
                atomicWriteBytes(File(outDir, FILE_GOOGLE_ACCOUNTS), decGoogleAccounts.bytes)
            }
            if (decScope is DecryptedCredential.Present) {
                atomicWriteBytes(File(outDir, FILE_USER_SCOPE), decScope.bytes)
            }
            if (decExtras.isNotEmpty()) {
                val outExtra = File(outDir, DIR_EXTRA_CREDS)
                ensureSecureDir(outExtra)
                for ((relPath, bytes) in decExtras) {
                    atomicWriteBytes(File(outExtra, encodeRelPath(relPath)), bytes)
                }
            }
            writeMeta(outDir, meta)
            exported++
        }
        exported
    }

    /**
     * Imports portable plaintext account snapshots from [importDir] into [accountsRoot],
     * re-encrypting each credential with this device's active [cipher].
     */
    fun importPortableAccounts(importDir: File): Int = synchronized(lock) {
        val dirs = importDir.listFiles()?.filter { it.isDirectory } ?: return 0
        var imported = 0
        for (dir in dirs) {
            val srcPrimary = File(dir, FILE_PRIMARY_TOKEN)
            val srcJetski = File(dir, FILE_JETSKI_TOKEN)
            val srcOauthCreds = File(dir, FILE_OAUTH_CREDS)
            val srcGoogleAccounts = File(dir, FILE_GOOGLE_ACCOUNTS)
            val srcScope = File(dir, FILE_USER_SCOPE)
            val srcExtraDir = File(dir, DIR_EXTRA_CREDS)
            val srcExtraFiles = srcExtraDir.listFiles()?.filter { it.isFile }.orEmpty()
            if (!srcPrimary.isFile && !srcJetski.isFile && !srcOauthCreds.isFile && srcExtraFiles.isEmpty()) continue

            val fallbackEmail = readEmailFromTokenFile(srcPrimary, encrypted = false)
                ?: readEmailFromTokenFile(srcJetski, encrypted = false)
                ?: readEmailFromTokenFile(srcOauthCreds, encrypted = false)
                ?: readEmailFromGoogleAccountsFile(srcGoogleAccounts, encrypted = false)
                ?: srcExtraFiles.firstNotNullOfOrNull { readEmailFromTokenFile(it, encrypted = false) }
            val meta = readMeta(dir, dir.name, fallbackEmail) ?: continue
            val targetId = accountIdForEmail(meta.email)
            val dstDir = File(accountsRoot, targetId)
            ensureSecureDir(accountsRoot)
            ensureSecureDir(dstDir)

            val okPrimary = copyCredentialIfPresent(srcPrimary, File(dstDir, FILE_PRIMARY_TOKEN))
            val okJetski = copyCredentialIfPresent(srcJetski, File(dstDir, FILE_JETSKI_TOKEN))
            val okOauthCreds = copyCredentialIfPresent(srcOauthCreds, File(dstDir, FILE_OAUTH_CREDS))
            val okGoogleAccounts = copyCredentialIfPresent(srcGoogleAccounts, File(dstDir, FILE_GOOGLE_ACCOUNTS))
            val okScope = copyCredentialIfPresent(srcScope, File(dstDir, FILE_USER_SCOPE))
            var okExtras = true
            if (srcExtraFiles.isNotEmpty()) {
                val dstExtraDir = File(dstDir, DIR_EXTRA_CREDS)
                ensureSecureDir(dstExtraDir)
                for (ef in srcExtraFiles) {
                    if (!copyCredentialIfPresent(ef, File(dstExtraDir, ef.name))) {
                        okExtras = false
                        break
                    }
                }
            }
            if (!okPrimary || !okJetski || !okOauthCreds || !okGoogleAccounts || !okScope || !okExtras) continue

            writeMeta(dstDir, meta.copy(id = targetId))
            imported++
        }
        imported
    }

    /**
     * Self-heals account state after an in-place (Lite) app update or backup restore:
     * 1. Captures the currently active account using the current (resilient) cipher.
     * 2. Removes an orphaned credential-user-scope / google_accounts.json file when no OAuth token files exist.
     * 3. Prunes inactive snapshots whose credentials cannot be decrypted on this device/ROM.
     */
    fun reconcileAccountsAfterUpdateOrRestore(): Int = synchronized(lock) {
        var repaired = 0
        if (!hasActiveTokenFiles()) {
            if (userScopeFile.exists() && runCatching { userScopeFile.delete() }.getOrDefault(false)) {
                repaired++
            }
            if (googleAccountsFile.exists() && runCatching { googleAccountsFile.delete() }.getOrDefault(false)) {
                repaired++
            }
        } else {
            if (captureActiveAccountLockedIfPresent() != null) {
                repaired++
            }
        }
        val activeEmail = getActiveEmail()?.lowercase()
        val dirs = accountsRoot.listFiles()?.filter { it.isDirectory } ?: return repaired
        for (dir in dirs) {
            val meta = readMeta(dir, dir.name, null)
            if (meta != null && activeEmail != null && meta.email.equals(activeEmail, ignoreCase = true)) {
                continue
            }
            if (!hasSnapshotCredentials(dir)) {
                if (dir.deleteRecursively()) repaired++
                continue
            }
            val decPrimary = readDecryptedCredential(File(dir, FILE_PRIMARY_TOKEN))
            val decJetski = readDecryptedCredential(File(dir, FILE_JETSKI_TOKEN))
            val decOauthCreds = readDecryptedCredential(File(dir, FILE_OAUTH_CREDS))
            val decGoogleAccounts = readDecryptedCredential(File(dir, FILE_GOOGLE_ACCOUNTS))
            val decScope = readDecryptedCredential(File(dir, FILE_USER_SCOPE))
            val decExtras = readDecryptedExtraCredentials(File(dir, DIR_EXTRA_CREDS))
            if (decPrimary == null || decJetski == null || decOauthCreds == null ||
                decGoogleAccounts == null || decScope == null || decExtras == null
            ) {
                if (dir.deleteRecursively()) repaired++
            }
        }
        repaired
    }

    /**
     * Marks the current active account as quota-exhausted and selects the best available
     * fallback account (if any) without swapping active credential files on disk.
     * Callers should stop the Hub process before calling [switchToAccount].
     */
    fun markCurrentQuotaExhaustedAndSelectNext(
        cooldownMs: Long = DEFAULT_QUOTA_COOLDOWN_MS
    ): AccountProfile? = synchronized(lock) {
        val current = captureActiveAccountLockedIfPresent() ?: return null
        val now = System.currentTimeMillis()
        val currentDir = File(accountsRoot, current.id)
        val exhausted = current.copy(
            quotaExhaustedAt = now,
            cooldownUntil = now + cooldownMs,
            isActive = true
        )
        writeMeta(currentDir, exhausted)

        val candidates = (accountsRoot.listFiles()?.filter { it.isDirectory } ?: emptyList())
            .mapNotNull { dir ->
                val meta = readMeta(dir, dir.name, null) ?: return@mapNotNull null
                if (!hasSnapshotCredentials(dir) || meta.id == current.id) null else meta
            }

        if (candidates.isEmpty()) return null

        // Prefer accounts whose cooldown has expired; if none, return null so we don't thrash
        val ready = candidates.filter { !it.isInCooldown(now) }
        return ready.minWithOrNull(
            compareBy<AccountProfile> { it.quotaExhaustedAt }.thenByDescending { it.lastUsedAt }
        )
    }

    /**
     * Marks the current active account as quota-exhausted and immediately switches to the
     * best available fallback account.
     */
    @Deprecated(
        message = "Use markCurrentQuotaExhaustedAndSelectNext() and switchToAccount() after stopping the Hub",
        replaceWith = ReplaceWith("markCurrentQuotaExhaustedAndSelectNext(cooldownMs)")
    )
    fun markCurrentQuotaExhaustedAndPickNext(
        cooldownMs: Long = DEFAULT_QUOTA_COOLDOWN_MS
    ): AccountProfile? {
        val chosen = markCurrentQuotaExhaustedAndSelectNext(cooldownMs) ?: return null
        return switchToAccount(chosen.id, clearCooldown = false)
    }

    private fun captureActiveAccountLockedIfPresent(markUsed: Boolean = false): AccountProfile? {
        return try {
            saveActiveProfile(markUsed)
        } catch (_: java.io.IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    private fun saveActiveProfile(markUsed: Boolean): AccountProfile? {
        val email = getActiveEmail() ?: return null
        if (email.endsWith("@custom.api", ignoreCase = true)) return null
        val isByokSynthetic = primaryTokenFile.isFile &&
            runCatching { primaryTokenFile.readText(Charsets.UTF_8).contains(AntigravityCustomApiStore.BYOK_TOKEN_PREFIX) }.getOrDefault(false)
        if (isByokSynthetic) return null
        val id = accountIdForEmail(email)
        val dir = File(accountsRoot, id)
        ensureSecureDir(accountsRoot)
        ensureSecureDir(dir)

        val okPrimary = copyCredentialIfPresent(primaryTokenFile, File(dir, FILE_PRIMARY_TOKEN))
        val okJetski = copyCredentialIfPresent(jetskiTokenFile, File(dir, FILE_JETSKI_TOKEN))
        val okOauthCreds = copyCredentialIfPresent(oauthCredsFile, File(dir, FILE_OAUTH_CREDS))
        val okGoogleAccounts = copyCredentialIfPresent(googleAccountsFile, File(dir, FILE_GOOGLE_ACCOUNTS))
        val okScope = copyCredentialIfPresent(userScopeFile, File(dir, FILE_USER_SCOPE))
        if (!okPrimary || !okJetski || !okOauthCreds || !okGoogleAccounts || !okScope) return null

        val extras = discoverExtraTokenFiles()
        val extraDir = File(dir, DIR_EXTRA_CREDS)
        if (extras.isNotEmpty()) {
            ensureSecureDir(extraDir)
            val homeCanon = runCatching { homeDir.canonicalPath }.getOrDefault(homeDir.absolutePath)
            for (ef in extras) {
                val efCanon = runCatching { ef.canonicalPath }.getOrDefault(ef.absolutePath)
                if (!efCanon.startsWith("$homeCanon/")) continue
                val rel = efCanon.removePrefix("$homeCanon/")
                if (!copyCredentialIfPresent(ef, File(extraDir, encodeRelPath(rel)))) {
                    return null
                }
            }
        } else if (extraDir.exists()) {
            runCatching { extraDir.deleteRecursively() }
        }

        val now = System.currentTimeMillis()
        val existing = readMeta(dir, id, email)
        val updated = AccountProfile(
            id = id,
            email = email,
            addedAt = existing?.addedAt ?: now,
            lastUsedAt = if (markUsed) now else existing?.lastUsedAt ?: now,
            quotaExhaustedAt = existing?.quotaExhaustedAt ?: 0L,
            cooldownUntil = existing?.cooldownUntil ?: 0L,
            isActive = true
        )
        writeMeta(dir, updated)
        return updated
    }

    /**
     * Dynamically discovers any additional OAuth token files written by newer agy/Gemini CLI
     * releases under ~/.gemini/ or ~/.config/antigravity/ (depth <= 2, <= 64 KB).
     */
    private fun discoverExtraTokenFiles(): List<File> {
        val knownPaths = standardCredentialFiles.map { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }.toSet()
        val roots = listOf(File(homeDir, ".gemini"), File(homeDir, ".config/antigravity"))
        val found = ArrayList<File>()
        for (root in roots) {
            if (!root.isDirectory) continue
            scanDirForTokenFiles(root, depth = 0, maxDepth = 2, knownPaths = knownPaths, out = found)
        }
        return found
    }

    private fun scanDirForTokenFiles(
        dir: File,
        depth: Int,
        maxDepth: Int,
        knownPaths: Set<String>,
        out: MutableList<File>
    ) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            val name = child.name
            if (child.isDirectory) {
                if (depth < maxDepth && name !in IGNORED_SCAN_DIRS) {
                    scanDirForTokenFiles(child, depth + 1, maxDepth, knownPaths, out)
                }
                continue
            }
            if (!child.isFile) continue
            if (name in IGNORED_SCAN_FILES || name.endsWith(".tmp") || name.endsWith(".log") || name.endsWith(".bak")) {
                continue
            }
            val size = child.length()
            if (size !in 16..MAX_DISCOVERED_TOKEN_BYTES) continue
            val canon = runCatching { child.canonicalPath }.getOrDefault(child.absolutePath)
            if (canon in knownPaths) continue
            val looksLikeToken = runCatching {
                val text = child.readText(Charsets.UTF_8)
                text.contains("\"refresh_token\"") ||
                    text.contains("\"access_token\"") ||
                    text.contains("\"id_token\"") ||
                    text.contains("\"id_token_email\"")
            }.getOrDefault(false)
            if (looksLikeToken) {
                out.add(child)
            }
        }
    }

    private fun readDecryptedExtraCredentials(extraDir: File): Map<String, ByteArray>? {
        if (!extraDir.isDirectory) return emptyMap()
        val files = extraDir.listFiles()?.filter { it.isFile }.orEmpty()
        if (files.isEmpty()) return emptyMap()
        val result = LinkedHashMap<String, ByteArray>(files.size)
        for (f in files) {
            val relPath = decodeRelPath(f.name) ?: continue
            val dec = readDecryptedCredential(f) ?: return null
            if (dec is DecryptedCredential.Present) {
                result[relPath] = dec.bytes
            }
        }
        return result
    }

    private fun resolveSafeHomeChild(relPath: String): File? {
        if (relPath.isBlank() || relPath.startsWith("/") || relPath.contains("..")) return null
        val target = File(homeDir, relPath)
        val homeCanon = runCatching { homeDir.canonicalPath }.getOrDefault(homeDir.absolutePath)
        val targetCanon = runCatching { target.canonicalPath }.getOrDefault(target.absolutePath)
        return if (targetCanon.startsWith("$homeCanon/")) target else null
    }

    private fun encodeRelPath(relPath: String): String {
        val sb = StringBuilder(relPath.length * 2)
        for (b in relPath.toByteArray(Charsets.UTF_8)) {
            sb.append(String.format("%02x", b.toInt() and 0xFF))
        }
        return "ex_$sb"
    }

    private fun decodeRelPath(encoded: String): String? {
        if (!encoded.startsWith("ex_")) return null
        val hex = encoded.removePrefix("ex_")
        if (hex.isEmpty() || hex.length % 2 != 0) return null
        val bytes = ByteArray(hex.length / 2)
        for (i in bytes.indices) {
            val v = hex.substring(i * 2, i * 2 + 2).toIntOrNull(16) ?: return null
            bytes[i] = v.toByte()
        }
        return bytes.toString(Charsets.UTF_8)
    }

    private fun readEmailFromTokenFile(file: File, encrypted: Boolean = false): String? {
        val content = readCredentialText(file, encrypted) ?: return null
        return extractEmailFromTokenJson(content)
    }

    private fun readEmailFromGoogleAccountsFile(file: File, encrypted: Boolean = false): String? {
        val content = readCredentialText(file, encrypted) ?: return null
        GOOGLE_ACCOUNTS_ACTIVE_REGEX.find(content)?.groupValues?.getOrNull(1)
            ?.let { unescapeJson(it).trim() }
            ?.takeIf { it.contains('@') }
            ?.let { return it }
        return extractEmailFromTokenJson(content)
    }

    private fun readEmailFromUserScopeFile(file: File): String? {
        val content = readCredentialText(file, encrypted = false) ?: return null
        extractEmailFromTokenJson(content)?.let { return it }
        return PLAIN_EMAIL_REGEX.find(content)?.value?.trim()?.takeIf { it.contains('@') }
    }

    private fun readCredentialText(file: File, encrypted: Boolean = false): String? {
        if (!file.isFile) return null
        return runCatching {
            val rawBytes = file.readBytes()
            val plainBytes = if (encrypted && cipher != null) {
                cipher.decrypt(rawBytes).getOrNull() ?: return@runCatching null
            } else {
                rawBytes
            }
            plainBytes.toString(Charsets.UTF_8)
        }.getOrNull()
    }

    /**
     * When Google silently refreshes an OAuth access token (~hourly), the refresh response often
     * omits `id_token` and `id_token_email`, while keeping the same `refresh_token`.
     * Match the active `refresh_token` against saved snapshots to preserve account identity.
     */
    private fun matchActiveRefreshTokenToSavedAccount(): String? {
        val activeTokens = buildList {
            for (f in listOf(primaryTokenFile, jetskiTokenFile, oauthCredsFile) + discoverExtraTokenFiles()) {
                val txt = readCredentialText(f, encrypted = false) ?: continue
                extractRefreshToken(txt)?.let { add(it) }
            }
        }
        if (activeTokens.isEmpty()) return null
        val dirs = accountsRoot.listFiles()?.filter { it.isDirectory } ?: return null
        for (dir in dirs) {
            val meta = readMeta(dir, dir.name, null) ?: continue
            val snapFiles = listOf(
                File(dir, FILE_PRIMARY_TOKEN),
                File(dir, FILE_JETSKI_TOKEN),
                File(dir, FILE_OAUTH_CREDS)
            ) + File(dir, DIR_EXTRA_CREDS).listFiles()?.filter { it.isFile }.orEmpty()
            for (sf in snapFiles) {
                val txt = readCredentialText(sf, encrypted = true) ?: continue
                val savedRefresh = extractRefreshToken(txt) ?: continue
                if (savedRefresh in activeTokens) {
                    return meta.email
                }
            }
        }
        return null
    }

    /**
     * Last-resort recovery for a live Google OAuth token whose `id_token`/`id_token_email` was
     * stripped by a silent refresh and whose `refresh_token` is not yet in any saved snapshot.
     * Only runs off the main thread for real Google access tokens (`ya29.*`) and caches results.
     */
    private fun fetchEmailFromGoogleUserInfo(): String? {
        val isMainThread = runCatching { Looper.getMainLooper()?.thread == Thread.currentThread() }.getOrDefault(false)
        if (isMainThread) return null

        val accessToken = (listOf(primaryTokenFile, jetskiTokenFile, oauthCredsFile) + discoverExtraTokenFiles())
            .firstNotNullOfOrNull { f ->
                val txt = readCredentialText(f, encrypted = false) ?: return@firstNotNullOfOrNull null
                extractAccessToken(txt)?.takeIf { it.startsWith("ya29.") }
            } ?: return null

        val cacheKey = accountIdForEmail(accessToken)
        userInfoEmailCache[cacheKey]?.let { return it }

        return runCatching {
            val conn = (URL("https://www.googleapis.com/oauth2/v2/userinfo").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3000
                readTimeout = 3000
                setRequestProperty("Authorization", "Bearer $accessToken")
                setRequestProperty("Accept", "application/json")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                extractEmailFromTokenJson(body)?.also { email ->
                    userInfoEmailCache[cacheKey] = email
                }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun extractRefreshToken(content: String): String? =
        REFRESH_TOKEN_JSON_REGEX.find(content)?.groupValues?.getOrNull(1)
            ?.let { unescapeJson(it).trim() }
            ?.takeIf { it.length >= 12 }

    private fun extractAccessToken(content: String): String? =
        ACCESS_TOKEN_JSON_REGEX.find(content)?.groupValues?.getOrNull(1)
            ?.let { unescapeJson(it).trim() }
            ?.takeIf { it.length >= 16 }

    private fun extractEmailFromTokenJson(content: String): String? {
        EMAIL_JSON_REGEX.find(content)?.groupValues?.getOrNull(1)
            ?.let { unescapeJson(it).trim() }
            ?.takeIf { it.contains('@') }
            ?.let { return it }

        for (regex in FALLBACK_EMAIL_JSON_REGEXES) {
            regex.find(content)?.groupValues?.getOrNull(1)
                ?.let { unescapeJson(it).trim() }
                ?.takeIf { it.contains('@') }
                ?.let { return it }
        }

        val jwt = ID_TOKEN_JSON_REGEX.find(content)?.groupValues?.getOrNull(1)?.let { unescapeJson(it) }
        if (!jwt.isNullOrBlank()) {
            val parts = jwt.split('.')
            if (parts.size >= 2) {
                val payload = decodeBase64Url(parts[1])?.toString(Charsets.UTF_8)
                if (!payload.isNullOrBlank()) {
                    for (regex in FALLBACK_EMAIL_JSON_REGEXES) {
                        regex.find(payload)?.groupValues?.getOrNull(1)
                            ?.let { unescapeJson(it).trim() }
                            ?.takeIf { it.contains('@') }
                            ?.let { return it }
                    }
                }
            }
        }
        return null
    }

    private fun decodeBase64Url(input: String): ByteArray? {
        val clean = input.trim().trimEnd('=')
        if (clean.isEmpty()) return null
        val out = ByteArray((clean.length * 3) / 4)
        var outPos = 0
        var buf = 0
        var bits = 0
        for (ch in clean) {
            val v = when (ch) {
                in 'A'..'Z' -> ch.code - 'A'.code
                in 'a'..'z' -> ch.code - 'a'.code + 26
                in '0'..'9' -> ch.code - '0'.code + 52
                '-', '+' -> 62
                '_', '/' -> 63
                else -> return null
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
        return if (outPos == out.size) out else out.copyOf(outPos)
    }

    private fun readMeta(dir: File, fallbackId: String, fallbackEmail: String?): AccountProfile? {
        val metaFile = File(dir, FILE_META)
        if (!metaFile.isFile) {
            val email = fallbackEmail
                ?: readEmailFromTokenFile(File(dir, FILE_PRIMARY_TOKEN), encrypted = true)
                ?: readEmailFromTokenFile(File(dir, FILE_JETSKI_TOKEN), encrypted = true)
                ?: readEmailFromTokenFile(File(dir, FILE_OAUTH_CREDS), encrypted = true)
                ?: readEmailFromGoogleAccountsFile(File(dir, FILE_GOOGLE_ACCOUNTS), encrypted = true)
                ?: return null
            val now = System.currentTimeMillis()
            return AccountProfile(
                id = fallbackId,
                email = email,
                addedAt = now,
                lastUsedAt = now
            )
        }
        return runCatching {
            val raw = metaFile.readText()
            val email = extractJsonString(raw, "email")?.trim()?.ifBlank { null } ?: fallbackEmail ?: ""
            if (email.isBlank()) return@runCatching null
            val now = System.currentTimeMillis()
            AccountProfile(
                id = extractJsonString(raw, "id")?.ifBlank { fallbackId } ?: fallbackId,
                email = email,
                addedAt = extractJsonLong(raw, "addedAt") ?: now,
                lastUsedAt = extractJsonLong(raw, "lastUsedAt") ?: now,
                quotaExhaustedAt = extractJsonLong(raw, "quotaExhaustedAt") ?: 0L,
                cooldownUntil = extractJsonLong(raw, "cooldownUntil") ?: 0L,
                nickname = extractJsonString(raw, "nickname")?.trim().orEmpty()
            )
        }.getOrNull()
    }

    fun setAccountNickname(accountId: String, nickname: String): Boolean = synchronized(lock) {
        if (accountId.isBlank() || accountId.contains('/') || accountId.contains("..")) return false
        val dir = File(accountsRoot, accountId)
        if (!dir.isDirectory) return false
        val existing = readMeta(dir, accountId, null) ?: return false
        writeMeta(dir, existing.copy(nickname = nickname.trim().take(40)))
        true
    }

    fun clearAccountCooldown(accountId: String): Boolean = synchronized(lock) {
        if (accountId.isBlank() || accountId.contains('/') || accountId.contains("..")) return false
        val dir = File(accountsRoot, accountId)
        if (!dir.isDirectory) return false
        val existing = readMeta(dir, accountId, null) ?: return false
        writeMeta(dir, existing.copy(quotaExhaustedAt = 0L, cooldownUntil = 0L))
        true
    }

    private fun writeMeta(dir: File, profile: AccountProfile) {
        ensureSecureDir(dir)
        val json = buildString {
            append('{')
            append("\"id\":\"").append(escapeJson(profile.id)).append("\",")
            append("\"email\":\"").append(escapeJson(profile.email)).append("\",")
            append("\"addedAt\":").append(profile.addedAt).append(',')
            append("\"lastUsedAt\":").append(profile.lastUsedAt).append(',')
            append("\"quotaExhaustedAt\":").append(profile.quotaExhaustedAt).append(',')
            append("\"cooldownUntil\":").append(profile.cooldownUntil)
            if (profile.nickname.isNotBlank()) {
                append(",\"nickname\":\"").append(escapeJson(profile.nickname)).append('"')
            }
            append('}')
        }
        atomicWriteText(File(dir, FILE_META), json)
    }

    private fun extractJsonString(raw: String, key: String): String? {
        val regex = Regex(""""${Regex.escape(key)}"\s*:\s*"((?:\\.|[^"\\])*)"""")
        val rawVal = regex.find(raw)?.groupValues?.getOrNull(1) ?: return null
        return unescapeJson(rawVal)
    }

    private fun extractJsonLong(raw: String, key: String): Long? {
        val regex = Regex(""""${Regex.escape(key)}"\s*:\s*(-?\d+)""")
        return regex.find(raw)?.groupValues?.getOrNull(1)?.toLongOrNull()
    }

    private fun escapeJson(value: String): String {
        val sb = StringBuilder(value.length + 8)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) sb.append(String.format("\\u%04x", ch.code)) else sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun unescapeJson(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    '"' -> { sb.append('"'); i += 2 }
                    '\\' -> { sb.append('\\'); i += 2 }
                    '/' -> { sb.append('/'); i += 2 }
                    'n' -> { sb.append('\n'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    'u' -> {
                        if (i + 5 < raw.length) {
                            val hex = raw.substring(i + 2, i + 6).toIntOrNull(16)
                            if (hex != null) {
                                sb.append(hex.toChar())
                                i += 6
                                continue
                            }
                        }
                        sb.append(next); i += 2
                    }
                    else -> { sb.append(next); i += 2 }
                }
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    private fun copyCredentialIfPresent(src: File, dst: File): Boolean {
        if (!src.isFile) return true
        val bytes = runCatching { src.readBytes() }.getOrNull() ?: return false
        val out = if (cipher != null) {
            cipher.encrypt(bytes).getOrNull() ?: return false
        } else {
            bytes
        }
        return runCatching { atomicWriteBytes(dst, out); true }.getOrDefault(false)
    }

    private sealed class DecryptedCredential {
        object Absent : DecryptedCredential()
        class Present(val bytes: ByteArray) : DecryptedCredential()
    }

    private fun readDecryptedCredential(src: File): DecryptedCredential? {
        if (!src.isFile) return DecryptedCredential.Absent
        val bytes = runCatching { src.readBytes() }.getOrNull() ?: return null
        val plain = if (cipher != null) {
            cipher.decrypt(bytes).getOrNull() ?: return null
        } else {
            bytes
        }
        return DecryptedCredential.Present(plain)
    }

    private fun applyDecryptedCredential(cred: DecryptedCredential, dst: File) {
        when (cred) {
            is DecryptedCredential.Present -> atomicWriteBytes(dst, cred.bytes)
            is DecryptedCredential.Absent -> runCatching { dst.delete() }
        }
    }

    private fun atomicWriteText(target: File, content: String) {
        atomicWriteBytes(target, content.toByteArray(Charsets.UTF_8))
    }

    private fun atomicWriteBytes(target: File, bytes: ByteArray) {
        target.parentFile?.let { ensureSecureDir(it) }
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeBytes(ByteArray(0))
        runCatching { Os.chmod(tmp.absolutePath, 0b110000000) } // 0600
        tmp.writeBytes(bytes)
        runCatching { Os.chmod(tmp.absolutePath, 0b110000000) } // 0600
        if (!tmp.renameTo(target)) {
            target.writeBytes(bytes)
            runCatching { Os.chmod(target.absolutePath, 0b110000000) }
            tmp.delete()
        }
    }

    private fun ensureSecureDir(dir: File) {
        if (!dir.exists()) dir.mkdirs()
        runCatching { Os.chmod(dir.absolutePath, 0b111000000) } // 0700
    }

    companion object {
        private const val PREFS_NAME = "antigravity_prefs"

        fun createDefaultCipher(context: Context): CredentialCipher =
            ResilientCredentialCipher(context.applicationContext.noBackupFilesDir)
        private const val KEY_AUTO_SWITCH_QUOTA = "auto_switch_quota_exhausted"
        private const val FILE_META = "meta.json"
        private const val FILE_PRIMARY_TOKEN = "antigravity-oauth-token"
        private const val FILE_JETSKI_TOKEN = "jetski-standalone-oauth-token"
        private const val FILE_OAUTH_CREDS = "oauth_creds.json"
        private const val FILE_GOOGLE_ACCOUNTS = "google_accounts.json"
        private const val FILE_USER_SCOPE = "credential-user-scope"
        private const val DIR_EXTRA_CREDS = "extra_creds"
        private const val MAX_DISCOVERED_TOKEN_BYTES = 65536L
        const val DEFAULT_QUOTA_COOLDOWN_MS = 30L * 60L * 1000L

        private val IGNORED_SCAN_DIRS = setOf("conversations", "brain", "skills", "tmp", "cache", "logs", "plugins", "extensions")
        private val IGNORED_SCAN_FILES = setOf("settings.json", "config.json", "mcp_config.json", "mcp_oauth_tokens.json", "projects.json", "installation_id")
        private val userInfoEmailCache = ConcurrentHashMap<String, String>()

        private val EMAIL_JSON_REGEX = Regex(""""id_token_email"\s*:\s*"([^"]+)"""")
        private val GOOGLE_ACCOUNTS_ACTIVE_REGEX = Regex(""""active"\s*:\s*"([^"]+)"""")
        private val FALLBACK_EMAIL_JSON_REGEXES = listOf(
            Regex(""""account_email"\s*:\s*"([^"]+)""""),
            Regex(""""user_email"\s*:\s*"([^"]+)""""),
            Regex(""""email"\s*:\s*"([^"]+)"""")
        )
        private val ID_TOKEN_JSON_REGEX = Regex(""""id_token"\s*:\s*"([^"]+)"""")
        private val REFRESH_TOKEN_JSON_REGEX = Regex(""""refresh_token"\s*:\s*"([^"]+)"""")
        private val ACCESS_TOKEN_JSON_REGEX = Regex(""""access_token"\s*:\s*"([^"]+)"""")
        private val PLAIN_EMAIL_REGEX = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")

        fun accountIdForEmail(email: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(email.trim().lowercase().toByteArray(Charsets.UTF_8))
            return digest.take(12).joinToString("") { "%02x".format(it) }
        }

        /**
         * Formats remaining cooldown duration as human-readable text (e.g. "18m left", "1h 12m left"),
         * or empty string when cooldown has expired.
         */
        fun formatCooldownRemaining(
            cooldownUntilMs: Long,
            nowMs: Long = System.currentTimeMillis()
        ): String {
            val remainingMs = cooldownUntilMs - nowMs
            if (remainingMs <= 0L) return ""
            val totalMinutes = ((remainingMs + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
            val hours = totalMinutes / 60
            val minutes = totalMinutes % 60
            return when {
                hours > 0 && minutes > 0 -> "${hours}h ${minutes}m left"
                hours > 0 -> "${hours}h left"
                else -> "${minutes}m left"
            }
        }

        fun isQuotaExhaustedSignal(text: String?): Boolean {
            if (text.isNullOrBlank()) return false
            val lower = text.lowercase()
            return lower.contains("resource_exhausted") ||
                lower.contains("quota exhausted") ||
                lower.contains("quota exceeded") ||
                lower.contains("exceeded your current quota") ||
                lower.contains("you have reached your") ||
                lower.contains("usage limit reached") ||
                lower.contains("rate limit exceeded") ||
                lower.contains("model quota") ||
                lower.contains("capacity exhausted") ||
                (lower.contains("429") && (lower.contains("quota") || lower.contains("rate") || lower.contains("limit") || lower.contains("too many requests")))
        }
    }
}
