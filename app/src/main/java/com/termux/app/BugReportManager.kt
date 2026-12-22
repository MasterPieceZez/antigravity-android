package com.termux.app

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.webkit.WebViewCompat
import com.termux.BuildConfig
import com.termux.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Opt-in, transparent, encrypted crash & bug reporting manager.
 *
 * - Default OFF; never enables itself automatically.
 * - One-time update prompt asks once and never nags again.
 * - Zero background uploads without user consent; preview dialog shows exact JSON before sending.
 * - Uses RSA-OAEP-256 + AES-256-GCM envelope encryption over HTTPS (bugs.plazix.xyz).
 */
object BugReportManager {

    private const val PREFS_NAME = "agy_bug_reports"
    private const val KEY_ENABLED = "opt_in_enabled"
    private const val KEY_UPDATE_PROMPT_SHOWN = "update_prompt_shown_v1"
    private const val KEY_LAST_COOLDOWN_PREFIX = "fp_cooldown_"
    private const val MAX_PENDING_REPORTS = 3
    private const val COOLDOWN_MS = 24L * 60L * 60L * 1000L
    private const val PENDING_DIR_NAME = "agy_bug_reports_pending"
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000

    private val crashHandlerInstalled = AtomicBoolean(false)
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var appContextRef: Context? = null

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, enabled)
            .apply()
    }

    fun hasShownOneTimePrompt(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_UPDATE_PROMPT_SHOWN, false)

    fun markOneTimePromptShown(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_UPDATE_PROMPT_SHOWN, true)
            .apply()
    }

    private fun pendingDir(context: Context): File =
        File(context.noBackupFilesDir, PENDING_DIR_NAME).apply { mkdirs() }

    /**
     * Installs an uncaught exception hook that chains onto any existing handler (e.g. TermuxCrashUtils).
     * Never performs network IO inside the crash handler — writes a redacted snapshot to disk only.
     */
    fun installCrashHandler(context: Context) {
        val appCtx = context.applicationContext
        appContextRef = appCtx
        if (!crashHandlerInstalled.compareAndSet(false, true)) return

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                savePendingSnapshot(
                    context = appCtx,
                    category = "crash",
                    throwable = throwable,
                    message = throwable.message ?: throwable.javaClass.simpleName,
                    enforceCooldown = false
                )
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    /**
     * Records a high-signal non-fatal failure from a core subsystem (proxy, backup, bridge, updater, cipher).
     * Automatically drops expected network/user-input/cancellation noise and applies a 24h cooldown per bug.
     */
    fun recordNonFatal(
        category: String,
        message: String,
        throwable: Throwable? = null,
        context: Context? = appContextRef
    ) {
        val ctx = context?.applicationContext ?: return
        if (BugReportPayloadBuilder.isLikelyNoise(category, throwable, message)) return
        runCatching {
            savePendingSnapshot(
                context = ctx,
                category = category,
                throwable = throwable,
                message = message,
                enforceCooldown = true
            )
        }
    }

    private fun savePendingSnapshot(
        context: Context,
        category: String,
        throwable: Throwable?,
        message: String,
        enforceCooldown: Boolean
    ) {
        val stackTrace = if (throwable != null) {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            sw.toString()
        } else {
            ""
        }
        val excClass = throwable?.javaClass?.name ?: "RuntimeError"
        val cleanCategory = BugReportPayloadBuilder.normalizeCategory(category)
        val fp = BugReportPayloadBuilder.computeFingerprint(cleanCategory, excClass, stackTrace)

        if (enforceCooldown) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val key = KEY_LAST_COOLDOWN_PREFIX + fp
            val now = System.currentTimeMillis()
            val last = prefs.getLong(key, 0L)
            if (now - last < COOLDOWN_MS) return
            prefs.edit().putLong(key, now).apply()
        }

        val input = buildReportInput(
            context = context,
            category = cleanCategory,
            errorClass = excClass,
            message = message,
            stackTrace = stackTrace,
            includeLogs = true
        )
        val json = BugReportPayloadBuilder.buildPayloadJson(input, includeDeviceModel = true, includeLogs = true)
        val dir = pendingDir(context)
        val outFile = File(dir, "${System.currentTimeMillis()}_${cleanCategory}_${fp}.json")
        outFile.writeText(json.toString())

        // Keep at most MAX_PENDING_REPORTS snapshots on disk.
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
        files.drop(MAX_PENDING_REPORTS).forEach { runCatching { it.delete() } }
    }

    fun getLatestPendingReport(context: Context): Pair<File, JSONObject>? {
        val files = pendingDir(context)
            .listFiles { f -> f.isFile && f.name.endsWith(".json") }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
        for (f in files) {
            val obj = runCatching { JSONObject(f.readText()) }.getOrNull()
            if (obj != null) return f to obj
            runCatching { f.delete() }
        }
        return null
    }

    fun clearPendingReport(file: File?) {
        if (file != null) runCatching { file.delete() }
    }

    fun collectRedactedLogs(): List<String> {
        val lines = ArrayList<String>(BugReportPayloadBuilder.MAX_LOG_LINES)
        runCatching {
            val agy = AntigravityEngine.readLogTail(32 * 1024).trim()
            if (agy.isNotEmpty()) {
                lines.add("=== agy.log ===")
                lines.addAll(agy.lines().takeLast(90))
            }
        }
        runCatching {
            val xray = AntigravityProxyManager.readXrayLogTail(16 * 1024).trim()
            if (xray.isNotEmpty()) {
                lines.add("=== xray.log ===")
                lines.addAll(xray.lines().takeLast(45))
            }
        }
        runCatching {
            val install = AntigravityEngine.readInstallLogTail(8 * 1024).trim()
            if (install.isNotEmpty()) {
                lines.add("=== install.log ===")
                lines.addAll(install.lines().takeLast(25))
            }
        }
        return lines.takeLast(BugReportPayloadBuilder.MAX_LOG_LINES)
    }

    fun buildReportInput(
        context: Context,
        category: String,
        errorClass: String = "",
        message: String = "",
        stackTrace: String = "",
        userNote: String = "",
        includeLogs: Boolean = true
    ): BugReportPayloadBuilder.ReportInput {
        val webViewVer = runCatching {
            WebViewCompat.getCurrentWebViewPackage(context)?.versionName.orEmpty()
        }.getOrDefault("")
        val xrayInstalled = runCatching { AntigravityProxyManager.isCoreInstalled() }.getOrDefault(false)
        val xrayVersion = runCatching { AntigravityProxyManager.getInstalledCoreVersion().orEmpty() }.getOrDefault("")
        val proxyRunning = runCatching { AntigravityProxyManager.isRunning() }.getOrDefault(false)
        val hubRunning = runCatching {
            val customUrl = AntigravityEngine.getCustomHubUrl(context)
            if (customUrl != null) {
                val uri = java.net.URI(customUrl)
                val host = uri.host
                val port = when {
                    uri.port > 0 -> uri.port
                    uri.scheme.equals("https", true) -> 443
                    else -> 80
                }
                if (host != null && (host == "127.0.0.1" || host.equals("localhost", true))) {
                    AntigravityEngine.isPortOpen(port, 120)
                } else {
                    true
                }
            } else {
                AntigravityEngine.isPortOpen(AntigravityEngine.HUB_PORT, 80)
            }
        }.getOrDefault(false)
        val locale = runCatching {
            AntigravityLocaleHelper.resolveEffectiveLanguage(context)
        }.getOrDefault("en")

        return BugReportPayloadBuilder.ReportInput(
            category = category,
            errorClass = errorClass,
            message = message,
            stackTrace = stackTrace,
            logs = if (includeLogs) collectRedactedLogs() else emptyList(),
            userNote = userNote,
            appVersion = BuildConfig.VERSION_NAME,
            appCode = BuildConfig.VERSION_CODE,
            appVariant = if (BuildConfig.AGY_LITE_UPDATE) "lite" else "standalone",
            appLocale = locale,
            sdk = Build.VERSION.SDK_INT,
            release = Build.VERSION.RELEASE.orEmpty(),
            abi = runCatching { Build.SUPPORTED_ABIS?.firstOrNull().orEmpty() }.getOrDefault(""),
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            webViewVersion = webViewVer,
            proxyEnabled = proxyRunning,
            xrayInstalled = xrayInstalled,
            xrayVersion = xrayVersion,
            hubRunning = hubRunning
        )
    }

    /**
     * Encrypts and uploads a JSON payload to bugs.plazix.xyz over HTTPS.
     * Routes through the local in-app Xray proxy automatically if running.
     * Always fails gracefully with short timeouts (8s) so app UX is never blocked.
     */
    suspend fun sendEncryptedReport(context: Context, payload: JSONObject): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val envelope = BugReportPayloadBuilder.encryptEnvelope(payload.toString())
                val bytes = envelope.toByteArray(Charsets.UTF_8)
                val url = URL(BugReportPayloadBuilder.REPORT_ENDPOINT)
                val proxy = if (runCatching { AntigravityProxyManager.isRunning() }.getOrDefault(false)) {
                    Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", AntigravityProxyManager.HTTP_PORT))
                } else {
                    Proxy.NO_PROXY
                }
                val conn = (url.openConnection(proxy) as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    doOutput = true
                    useCaches = false
                    instanceFollowRedirects = false
                    setFixedLengthStreamingMode(bytes.size)
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("User-Agent", "AntigravityAndroid/${payload.optJSONObject("app")?.optString("version")}")
                }
                try {
                    conn.outputStream.use { it.write(bytes) }
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        val errBody = runCatching { conn.errorStream?.bufferedReader()?.readText().orEmpty() }.getOrDefault("")
                        throw IllegalStateException("Server returned HTTP $code${if (errBody.isNotBlank()) ": ${errBody.take(120)}" else ""}")
                    }
                    payload.optString("report_id", "ok")
                } finally {
                    conn.disconnect()
                }
            }
        }

    /**
     * Shown at most once on first launch after updating to beta5+.
     * Never turns reporting on automatically.
     */
    fun maybeShowOneTimePrompt(activity: Activity) {
        if (activity.isFinishing || activity.isDestroyed) return
        if (hasShownOneTimePrompt(activity)) return
        markOneTimePromptShown(activity)

        val builder = AntigravityDialogHelper.builder(activity)
            .setTitle(R.string.agy_bug_prompt_title)
            .setMessage(activity.getString(R.string.agy_bug_prompt_msg))
            .setPositiveButton(R.string.agy_bug_btn_enable) { _, _ ->
                setEnabled(activity, true)
                Toast.makeText(activity, activity.getString(R.string.agy_bug_toast_enabled), Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.agy_bug_btn_not_now) { _, _ ->
                setEnabled(activity, false)
            }
        AntigravityDialogHelper.showThemed(builder, activity)
    }

    /**
     * Prompts the user to preview & send a crash/error snapshot captured in a previous session.
     * Returns true if a prompt was shown.
     */
    fun maybeShowPendingCrashPrompt(activity: Activity): Boolean {
        if (activity.isFinishing || activity.isDestroyed) return false
        val (file, obj) = getLatestPendingReport(activity) ?: return false
        val errObj = obj.optJSONObject("error")
        val category = errObj?.optString("category", "crash").orEmpty()
        val isCrash = category == "crash"
        if (!isCrash && !isEnabled(activity)) return false

        val errTitle = if (isCrash) {
            activity.getString(R.string.agy_bug_crash_title)
        } else {
            activity.getString(R.string.agy_bug_issue_title, category)
        }
        val errMsg = buildString {
            append(
                if (isCrash) activity.getString(R.string.agy_bug_crash_intro)
                else activity.getString(R.string.agy_bug_issue_intro, category)
            )
            append("\n\n")
            append(errObj?.optString("class").orEmpty().substringAfterLast('.'))
            val m = errObj?.optString("message").orEmpty()
            if (m.isNotBlank()) append(": ").append(m.take(180))
            append("\n\n")
            append(activity.getString(R.string.agy_bug_pending_ask))
        }
        val b = AntigravityDialogHelper.builder(activity)
            .setTitle(errTitle)
            .setMessage(errMsg)
            .setPositiveButton(R.string.agy_bug_btn_preview_send) { _, _ ->
                showPreviewDialog(activity, existingPayload = obj, pendingFile = file)
            }
            .setNegativeButton(R.string.agy_bug_btn_discard) { _, _ ->
                clearPendingReport(file)
            }
        AntigravityDialogHelper.showThemed(b, activity)
        return true
    }

    /**
     * Opens the transparent Preview & Send dialog showing the exact JSON payload before encryption & upload.
     */
    fun showPreviewDialog(
        activity: Activity,
        category: String = "manual",
        existingPayload: JSONObject? = null,
        pendingFile: File? = null
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        uiScope.launch {
            val baseInput = if (existingPayload == null) {
                withContext(Dispatchers.IO) {
                    buildReportInput(
                        context = activity.applicationContext,
                        category = category,
                        errorClass = if (category == "manual") "ManualReport" else "",
                        message = if (category == "manual") "User-initiated diagnostic report" else "",
                        includeLogs = true
                    )
                }
            } else {
                null
            }

            if (activity.isFinishing || activity.isDestroyed) return@launch
            val palette = AntigravityDialogHelper.resolvePalette(activity)
            val dp = activity.resources.displayMetrics.density
            fun d(v: Int): Int = (v * dp).toInt()

            val root = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(d(16), d(10), d(16), d(6))
            }

            val info = TextView(activity).apply {
                text = activity.getString(R.string.agy_bug_preview_info)
                textSize = 11.5f
                setTextColor(palette.textSecondary)
            }
            root.addView(info)

            val noteInput = EditText(activity).apply {
                hint = activity.getString(R.string.agy_bug_note_hint)
                setText(existingPayload?.optString("user_note").orEmpty())
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                maxLines = 3
                setTextColor(palette.textPrimary)
                setHintTextColor(palette.textSecondary)
                textSize = 12.5f
            }
            root.addView(noteInput)

            val chkModel = CheckBox(activity).apply {
                text = activity.getString(R.string.agy_bug_chk_model)
                isChecked = true
                setTextColor(palette.textPrimary)
                textSize = 12f
            }
            val chkLogs = CheckBox(activity).apply {
                text = activity.getString(R.string.agy_bug_chk_logs)
                isChecked = true
                setTextColor(palette.textPrimary)
                textSize = 12f
            }
            root.addView(chkModel)
            root.addView(chkLogs)

            val previewTv = TextView(activity).apply {
                typeface = Typeface.MONOSPACE
                textSize = 10f
                textDirection = View.TEXT_DIRECTION_LTR
                gravity = Gravity.START
                setTextColor(palette.textPrimary)
                setBackgroundColor(palette.cardBg)
                setPadding(d(10), d(8), d(10), d(8))
                setTextIsSelectable(true)
            }
            val scroll = ScrollView(activity).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    d(220)
                ).apply { topMargin = d(8) }
                addView(previewTv)
            }
            root.addView(scroll)

            fun currentPayload(): JSONObject {
                val note = noteInput.text?.toString().orEmpty()
                return if (baseInput != null) {
                    BugReportPayloadBuilder.buildPayloadJson(
                        input = baseInput,
                        includeDeviceModel = chkModel.isChecked,
                        includeLogs = chkLogs.isChecked,
                        userNoteOverride = note
                    )
                } else {
                    val copy = JSONObject(existingPayload!!.toString())
                    val dev = copy.optJSONObject("device") ?: JSONObject().also { copy.put("device", it) }
                    if (!chkModel.isChecked) {
                        dev.put("manufacturer", "omitted")
                        dev.put("model", "omitted")
                    }
                    if (!chkLogs.isChecked) {
                        copy.put("logs", org.json.JSONArray())
                    }
                    copy.put("user_note", BugReportPayloadBuilder.redactDeep(note.trim()).take(1000))
                    copy
                }
            }

            fun refreshPreview() {
                val p = currentPayload()
                val text = p.toString(2)
                previewTv.text = if (text.length > 6000) {
                    text.take(6000) + activity.getString(R.string.agy_bug_preview_truncated, text.length)
                } else {
                    text
                }
            }
            chkModel.setOnCheckedChangeListener { _, _ -> refreshPreview() }
            chkLogs.setOnCheckedChangeListener { _, _ -> refreshPreview() }
            refreshPreview()

            val builder = AntigravityDialogHelper.builder(activity)
                .setTitle(R.string.agy_bug_preview_title)
                .setView(root)
                .setPositiveButton(R.string.agy_bug_btn_send) { _, _ ->
                    val payload = currentPayload()
                    Toast.makeText(activity, activity.getString(R.string.agy_bug_toast_sending), Toast.LENGTH_SHORT).show()
                    uiScope.launch {
                        val res = sendEncryptedReport(activity.applicationContext, payload)
                        res.onSuccess { rid ->
                            clearPendingReport(pendingFile)
                            Toast.makeText(
                                activity,
                                activity.getString(R.string.agy_bug_toast_sent, rid.take(8)),
                                Toast.LENGTH_LONG
                            ).show()
                        }.onFailure { err ->
                            Toast.makeText(
                                activity,
                                activity.getString(
                                    R.string.agy_bug_toast_failed,
                                    err.message?.take(80) ?: activity.getString(R.string.agy_bug_network_error)
                                ),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
                .setNegativeButton(R.string.agy_btn_close, null)
            AntigravityDialogHelper.showThemed(builder, activity)
        }
    }
}
