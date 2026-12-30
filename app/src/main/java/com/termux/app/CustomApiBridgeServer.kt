package com.termux.app

import android.content.Context
import android.system.Os
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Loopback-only (`127.0.0.1:4402`) universal API adapter that translates `agy --hub`'s native
 * Gemini Developer API requests (`GOOGLE_GEMINI_BASE_URL=http://127.0.0.1:4402`) to:
 * - Any OpenAI-Compatible API (OpenAI, OpenRouter, 9Router, OpenCode, DeepSeek, Groq, xAI, Ollama, vLLM, etc.)
 * - Anthropic Native Messages API
 * - Gemini Native API / Custom Gemini reverse proxies (direct passthrough with model rewrite)
 *
 * Supports real-time SSE streaming, reasoning/thinking blocks, image attachments, and full agentic tool calling.
 */
class CustomApiBridgeServer(
    private val context: Context?,
    private val port: Int = AntigravityCustomApiStore.BRIDGE_PORT,
    private val profileProvider: () -> CustomApiProfile? = { context?.let { AntigravityCustomApiStore.getActiveProfile(it) } },
    private val tokenProvider: () -> String = { AntigravityEngine.getOrCreateBridgeToken() }
) {
    private val running = AtomicBoolean(false)
    @Volatile
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private val pool = Executors.newCachedThreadPool()
    private val activeProcesses = ConcurrentHashMap<String, Process>()
    private val activeConnections = ConcurrentHashMap<String, HttpURLConnection>()
    @Volatile
    private var cachedModelsKey: String = ""
    @Volatile
    private var cachedModelsAtMs: Long = 0L
    @Volatile
    private var cachedModelsList: List<String> = emptyList()

    fun isListening(): Boolean = running.get() && serverSocket?.isClosed == false

    fun getBoundPort(): Int = serverSocket?.localPort ?: port

    fun start() {
        if (!running.compareAndSet(false, true)) return
        acceptThread = Thread({
            try {
                val ss = ServerSocket(port, 32, InetAddress.getByName("127.0.0.1"))
                ss.reuseAddress = true
                serverSocket = ss
                while (running.get() && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: Exception) {
                        if (!running.get()) break else continue
                    }
                    pool.execute { handleClient(client) }
                }
            } catch (_: Exception) {
                // Port busy or stopped
            } finally {
                running.set(false)
            }
        }, "AgyCustomApiBridge").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        acceptThread?.interrupt()
        acceptThread = null
    }

    private fun handleClient(socket: Socket) {
        try {
            socket.soTimeout = 180_000
            val ins = BufferedInputStream(socket.getInputStream())
            val out = socket.getOutputStream()

            val requestLine = readAsciiLine(ins) ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0].uppercase(Locale.US)
            val fullPath = parts[1]

            val headers = LinkedHashMap<String, String>()
            while (true) {
                val line = readAsciiLine(ins) ?: break
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) {
                    headers[line.substring(0, idx).trim().lowercase(Locale.US)] = line.substring(idx + 1).trim()
                }
            }

            if (method == "GET" && fullPath.startsWith("/health")) {
                writeJsonResponse(out, 200, """{"ok":true}""")
                return
            }

            val pathOnly = fullPath.substringBefore('?')
            if (method == "GET" && (pathOnly == "/" || pathOnly == "/ui")) {
                serveCustomApiHubHtml(out)
                return
            }

            if (pathOnly.startsWith("/api/")) {
                val expectedToken = tokenProvider()
                val hdrTok = headers["x-bridge-token"].orEmpty()
                val qTok = extractQueryParam(fullPath, "t").orEmpty()
                if (expectedToken.isNotEmpty() && hdrTok != expectedToken && qTok != expectedToken) {
                    writeJsonResponse(out, 401, """{"error":"Unauthorized"}""")
                    return
                }
                val bodyBytes = if (method == "POST") readRequestBody(ins, headers) else ByteArray(0)
                handleHubApiRequest(method, pathOnly, fullPath, String(bodyBytes, Charsets.UTF_8), out)
                return
            }

            // Auth check: verify x-goog-api-key or ?key= matches our local bridge token
            val expectedToken = tokenProvider()
            val headerKey = headers["x-goog-api-key"].orEmpty()
            val queryKey = extractQueryParam(fullPath, "key").orEmpty()
            if (expectedToken.isNotEmpty() && headerKey != expectedToken && queryKey != expectedToken) {
                writeGeminiError(out, 401, "Unauthorized local custom API bridge request")
                return
            }

            val bodyBytes = readRequestBody(ins, headers)
            val bodyText = String(bodyBytes, Charsets.UTF_8)

            val profile = profileProvider()
            if (profile == null) {
                writeGeminiError(out, 503, "No active Custom API profile configured in Antigravity Control Center")
                return
            }

            if (pathOnly.endsWith(":countTokens")) {
                val approxTokens = (bodyText.length / 4).coerceAtLeast(1)
                writeJsonResponse(out, 200, """{"totalTokens":$approxTokens}""")
                return
            }

            val isStream = pathOnly.endsWith(":streamGenerateContent") || fullPath.contains("alt=sse")
            val requestedModel = extractRequestedModel(pathOnly)
            val targetModel = resolveTargetModel(profile, requestedModel)

            when (profile.apiType) {
                CustomApiType.GEMINI_NATIVE -> forwardGeminiNative(profile, targetModel, isStream, bodyBytes, out)
                CustomApiType.OPENAI_COMPATIBLE -> forwardOpenAiCompatible(profile, targetModel, isStream, bodyText, out)
                CustomApiType.ANTHROPIC_NATIVE -> forwardAnthropicNative(profile, targetModel, isStream, bodyText, out)
            }
        } catch (e: Exception) {
            runCatching {
                writeGeminiError(socket.getOutputStream(), 502, "Custom API bridge error: ${e.message ?: "unknown"}")
            }
        } finally {
            runCatching { socket.close() }
        }
    }

    private fun resolveTargetModel(profile: CustomApiProfile, requestedModel: String): String {
        val lower = requestedModel.lowercase(Locale.US)
        if (profile.fastModelId.isNotBlank() && (lower.contains("lite") || lower.contains("mini") || lower.contains("haiku"))) {
            return profile.fastModelId
        }
        return profile.modelId
    }

    // ---- Custom API Hub Web UI & Local API (/ui, /api/*) ----

    private fun serveCustomApiHubHtml(out: OutputStream) {
        val htmlBytes = runCatching {
            context?.assets?.open("custom_api_hub.html")?.use { it.readBytes() }
        }.getOrNull() ?: "<!doctype html><html><body><h3>Custom API UI asset missing</h3></body></html>".toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: text/html; charset=utf-8\r\n")
            append("Cache-Control: no-store\r\n")
            append("Content-Length: ${htmlBytes.size}\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.US_ASCII))
        out.write(htmlBytes)
        out.flush()
    }

    private fun profileToPublicJson(p: CustomApiProfile): JSONObject = JSONObject()
        .put("id", p.id)
        .put("name", p.name)
        .put("apiType", p.apiType.slug)
        .put("apiTypeLabel", p.apiType.displayName)
        .put("baseUrl", p.baseUrl)
        .put("modelId", p.modelId)
        .put("fastModelId", p.fastModelId)
        .put("hasKey", p.apiKey.isNotEmpty())
        .put("sendTools", p.sendTools)

    private fun handleHubApiRequest(
        method: String,
        pathOnly: String,
        fullPath: String,
        bodyText: String,
        out: OutputStream
    ) {
        when {
            method == "GET" && pathOnly == "/api/state" -> {
                val active = profileProvider()
                val all = context?.let { AntigravityCustomApiStore.listProfiles(it) } ?: listOfNotNull(active)
                val profilesArr = JSONArray()
                all.forEach { profilesArr.put(profileToPublicJson(it)) }
                val res = JSONObject()
                    .put("activeProfile", active?.let { profileToPublicJson(it) } ?: JSONObject.NULL)
                    .put("profiles", profilesArr)
                    .put("agyInstalled", AntigravityEngine.isAgyInstalled())
                    .put("workspaceDir", AntigravityEngine.HOME_DIR)
                writeJsonResponse(out, 200, res.toString())
            }

            method == "GET" && pathOnly == "/api/models" -> {
                val profile = profileProvider()
                if (profile == null) {
                    writeJsonResponse(out, 200, JSONObject().put("models", JSONArray()).put("error", "No active Custom API profile").toString())
                    return
                }
                val forceRefresh = extractQueryParam(fullPath, "refresh") == "1"
                val cacheKey = "${profile.id}|${profile.apiType.slug}|${profile.baseUrl}|${profile.apiKey.hashCode()}"
                val now = System.currentTimeMillis()
                if (!forceRefresh && cacheKey == cachedModelsKey && (now - cachedModelsAtMs) < 60_000L && cachedModelsList.isNotEmpty()) {
                    val arr = JSONArray()
                    cachedModelsList.forEach { arr.put(it) }
                    writeJsonResponse(out, 200, JSONObject()
                        .put("models", arr)
                        .put("activeModel", profile.modelId)
                        .put("cached", true)
                        .toString())
                    return
                }
                val res = if (context != null) {
                    runBlocking {
                        AntigravityCustomApiStore.fetchAvailableModels(context, profile.apiType, profile.baseUrl, profile.apiKey)
                    }
                } else {
                    Result.success(listOf(profile.modelId))
                }
                val outJson = JSONObject().put("activeModel", profile.modelId)
                res.onSuccess { list ->
                    val merged = LinkedHashSet<String>()
                    if (profile.modelId.isNotBlank()) merged.add(profile.modelId)
                    merged.addAll(list)
                    val finalList = merged.toList()
                    cachedModelsKey = cacheKey
                    cachedModelsAtMs = now
                    cachedModelsList = finalList
                    val arr = JSONArray()
                    finalList.forEach { arr.put(it) }
                    outJson.put("models", arr)
                }.onFailure { err ->
                    val arr = JSONArray()
                    if (profile.modelId.isNotBlank()) arr.put(profile.modelId)
                    outJson.put("models", arr)
                    outJson.put("error", err.message ?: "Failed to load models from endpoint")
                }
                writeJsonResponse(out, 200, outJson.toString())
            }

            method == "POST" && pathOnly == "/api/select-model" -> {
                val req = runCatching { JSONObject(bodyText) }.getOrNull()
                val modelId = req?.optString("modelId", "")?.trim().orEmpty()
                if (modelId.isEmpty() || context == null) {
                    writeJsonResponse(out, 400, """{"error":"Missing modelId"}""")
                    return
                }
                val updated = AntigravityCustomApiStore.updateActiveProfileModel(context, modelId)
                if (updated == null) {
                    writeJsonResponse(out, 400, """{"error":"Failed to update model"}""")
                } else {
                    writeJsonResponse(out, 200, JSONObject().put("ok", true).put("activeProfile", profileToPublicJson(updated)).toString())
                }
            }

            method == "POST" && pathOnly == "/api/select-profile" -> {
                val req = runCatching { JSONObject(bodyText) }.getOrNull()
                val profileId = req?.optString("profileId", "")?.trim().orEmpty()
                if (profileId.isEmpty() || context == null) {
                    writeJsonResponse(out, 400, """{"error":"Missing profileId"}""")
                    return
                }
                AntigravityCustomApiStore.setActiveProfileId(context, profileId)
                cachedModelsKey = ""
                val active = AntigravityCustomApiStore.getActiveProfile(context)
                writeJsonResponse(out, 200, JSONObject().put("ok", true).put("activeProfile", active?.let { profileToPublicJson(it) } ?: JSONObject.NULL).toString())
            }

            method == "GET" && pathOnly == "/api/chats" -> {
                val chatsFile = File(AntigravityEngine.BRIDGE_DIR, "custom_api_chats.json")
                val raw = if (chatsFile.isFile) runCatching { chatsFile.readText(Charsets.UTF_8) }.getOrNull() else null
                val valid = if (!raw.isNullOrBlank() && raw.trim().startsWith("[")) raw else "[]"
                writeJsonResponse(out, 200, valid)
            }

            method == "POST" && pathOnly == "/api/chats/save" -> {
                val trimmed = bodyText.trim()
                if (!trimmed.startsWith("[")) {
                    writeJsonResponse(out, 400, """{"error":"Expected JSON array"}""")
                    return
                }
                runCatching {
                    val dir = File(AntigravityEngine.BRIDGE_DIR).apply { if (!exists()) mkdirs() }
                    val target = File(dir, "custom_api_chats.json")
                    val tmp = File(dir, "custom_api_chats.json.tmp")
                    tmp.writeText(trimmed, Charsets.UTF_8)
                    runCatching { Os.chmod(tmp.absolutePath, 0b110000000) }
                    if (!tmp.renameTo(target)) {
                        target.writeText(trimmed, Charsets.UTF_8)
                        tmp.delete()
                    }
                }
                writeJsonResponse(out, 200, """{"ok":true}""")
            }

            method == "POST" && pathOnly == "/api/chat/stop" -> {
                val reqId = runCatching { JSONObject(bodyText).optString("requestId") }.getOrNull().orEmpty()
                if (reqId.isNotEmpty()) {
                    activeProcesses.remove(reqId)?.destroyForcibly()
                    runCatching { activeConnections.remove(reqId)?.disconnect() }
                } else {
                    activeProcesses.values.forEach { runCatching { it.destroyForcibly() } }
                    activeProcesses.clear()
                    activeConnections.values.forEach { runCatching { it.disconnect() } }
                    activeConnections.clear()
                }
                writeJsonResponse(out, 200, """{"ok":true}""")
            }

            method == "POST" && pathOnly == "/api/chat/stream" -> {
                val req = runCatching { JSONObject(bodyText) }.getOrNull()
                if (req == null) {
                    writeJsonResponse(out, 400, """{"error":"Invalid JSON"}""")
                    return
                }
                val profile = profileProvider()
                if (profile == null) {
                    writeJsonResponse(out, 503, """{"error":"No active Custom API profile"}""")
                    return
                }
                val mode = req.optString("mode", "direct").lowercase(Locale.US)
                val requestId = req.optString("requestId", System.nanoTime().toString())
                if (mode == "agent" && AntigravityEngine.isAgyInstalled() && AntigravityEngine.isBootstrapReady()) {
                    streamAgentChatViaAgy(req, requestId, out)
                } else {
                    streamDirectChat(profile, req, requestId, out)
                }
            }

            else -> writeJsonResponse(out, 404, """{"error":"Not found"}""")
        }
    }

    private fun writeUiSse(out: OutputStream, event: JSONObject) {
        val line = "data: $event\n\n".toByteArray(Charsets.UTF_8)
        writeChunk(out, line, line.size)
    }

    private fun streamAgentChatViaAgy(req: JSONObject, requestId: String, out: OutputStream) {
        val prompt = req.optString("prompt", "").trim()
        val convId = req.optString("agyConversationId", "").trim()
        writeChunkedHeader(out, 200, "text/event-stream; charset=utf-8")
        if (prompt.isEmpty()) {
            writeUiSse(out, JSONObject().put("type", "error").put("message", "Prompt is empty"))
            writeChunkEnd(out)
            return
        }
        var proc: Process? = null
        try {
            if (context != null) AntigravityCustomApiStore.syncAgySettingsFile(context)
            val cmd = mutableListOf(
                AntigravityEngine.AGY_BIN,
                "--no-server",
                "--dangerously-skip-permissions",
                "--output-format", "stream-json"
            )
            if (convId.isNotEmpty()) {
                cmd.add("--conversation")
                cmd.add(convId)
            }
            cmd.add("-p")
            cmd.add(prompt)

            val pb = ProcessBuilder(cmd)
            pb.directory(File(AntigravityEngine.HOME_DIR).takeIf { it.isDirectory } ?: File("/"))
            val env = pb.environment()
            env.putAll(AntigravityEngine.buildTermuxEnv())
            if (context != null) {
                AntigravityProxyManager.applyHubEnvOverrides(context, env)
            }
            val bridgeUrl = "http://127.0.0.1:${getBoundPort()}"
            env["GEMINI_API_KEY"] = tokenProvider()
            env["GOOGLE_GEMINI_BASE_URL"] = bridgeUrl
            env["GEMINI_BASE_URL"] = bridgeUrl
            pb.redirectErrorStream(true)

            proc = pb.start()
            activeProcesses[requestId] = proc
            proc.outputStream.close()

            val reader = BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8))
            var emittedAnyText = false
            val stderrBuf = StringBuilder()
            while (true) {
                val line = reader.readLine() ?: break
                val trimmed = line.trim()
                if (!trimmed.startsWith("{")) {
                    if (trimmed.isNotEmpty() && stderrBuf.length < 1200) {
                        stderrBuf.append(trimmed).append('\n')
                    }
                    continue
                }
                val ev = runCatching { JSONObject(trimmed) }.getOrNull() ?: continue
                when (ev.optString("event")) {
                    "init" -> {
                        val cid = ev.optString("conversation_id")
                        if (cid.isNotEmpty()) {
                            writeUiSse(out, JSONObject().put("type", "init").put("conversationId", cid))
                        }
                    }
                    "step_update" -> {
                        val su = ev.optJSONObject("step_update") ?: continue
                        val st = su.optString("step_type")
                        val state = su.optString("state")
                        val thoughtDelta = su.optString("thought_delta").ifEmpty { su.optString("thinking_delta") }
                        if (thoughtDelta.isNotEmpty()) {
                            writeUiSse(out, JSONObject().put("type", "thinking").put("delta", thoughtDelta))
                        }
                        val textDelta = su.optString("text_delta")
                        if (textDelta.isNotEmpty()) {
                            emittedAnyText = true
                            writeUiSse(out, JSONObject().put("type", "text").put("delta", textDelta))
                        }
                        if (st.isNotEmpty() && st != "user_input" && st != "agent_response") {
                            val detail = su.optString("summary").ifEmpty {
                                su.optString("tool_name").ifEmpty { su.optString("command").ifEmpty { st } }
                            }
                            writeUiSse(out, JSONObject()
                                .put("type", "tool")
                                .put("name", st)
                                .put("state", state)
                                .put("detail", detail.take(240)))
                        }
                    }
                    "result" -> {
                        val res = ev.optJSONObject("result")
                        val status = res?.optString("status", "")
                        val respText = res?.optString("response", "").orEmpty()
                        val errMsg = res?.optString("error", "").orEmpty()
                        if (!emittedAnyText && respText.isNotEmpty()) {
                            emittedAnyText = true
                            writeUiSse(out, JSONObject().put("type", "text").put("delta", respText))
                        }
                        if (status.equals("ERROR", ignoreCase = true) || errMsg.isNotEmpty()) {
                            writeUiSse(out, JSONObject().put("type", "error").put("message", errMsg.ifEmpty { "Agent turn failed" }))
                        }
                        res?.optJSONObject("usage")?.let { u ->
                            writeUiSse(out, JSONObject()
                                .put("type", "usage")
                                .put("input", u.optInt("input_tokens", 0))
                                .put("output", u.optInt("output_tokens", 0)))
                        }
                    }
                }
            }
            val code = proc.waitFor()
            if (code != 0 && !emittedAnyText) {
                val detail = stderrBuf.toString().trim().ifEmpty { "agy exited with code $code" }
                writeUiSse(out, JSONObject().put("type", "error").put("message", detail))
            }
            writeUiSse(out, JSONObject().put("type", "done"))
        } catch (e: Exception) {
            writeUiSse(out, JSONObject().put("type", "error").put("message", e.message ?: "Agent stream error"))
            writeUiSse(out, JSONObject().put("type", "done"))
        } finally {
            activeProcesses.remove(requestId)
            runCatching { proc?.destroyForcibly() }
            writeChunkEnd(out)
        }
    }

    private fun streamDirectChat(profile: CustomApiProfile, req: JSONObject, requestId: String, out: OutputStream) {
        writeChunkedHeader(out, 200, "text/event-stream; charset=utf-8")
        val targetModel = req.optString("modelId", "").trim().ifEmpty { profile.modelId }
        val messagesArr = req.optJSONArray("messages") ?: JSONArray()
        var conn: HttpURLConnection? = null
        try {
            when (profile.apiType) {
                CustomApiType.OPENAI_COMPATIBLE -> {
                    val payload = JSONObject()
                        .put("model", targetModel)
                        .put("messages", messagesArr)
                        .put("stream", true)
                        .put("max_tokens", profile.maxOutputTokens.coerceIn(1024, 65536))
                    val urlStr = buildOpenAiChatCompletionsUrl(profile.baseUrl)
                    conn = openUpstreamConnection(urlStr).apply {
                        if (profile.apiKey.isNotEmpty()) setRequestProperty("Authorization", "Bearer ${profile.apiKey}")
                        setRequestProperty("Accept", "text/event-stream")
                        if (urlStr.contains("openrouter.ai", ignoreCase = true)) {
                            setRequestProperty("HTTP-Referer", "https://github.com/MasterPieceZez/antigravity-android")
                            setRequestProperty("X-Title", "Antigravity Android")
                        }
                    }
                    activeConnections[requestId] = conn
                    conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    if (code !in 200..299) {
                        val errBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                        val msg = extractUpstreamErrorMessage(errBody).ifBlank { "HTTP $code" }
                        writeUiSse(out, JSONObject().put("type", "error").put("message", msg))
                        writeUiSse(out, JSONObject().put("type", "done"))
                        return
                    }
                    val reader = BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        if (data.isEmpty() || data == "[DONE]") continue
                        val chunk = runCatching { JSONObject(data) }.getOrNull() ?: continue
                        val delta = chunk.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")
                        if (delta != null) {
                            val reasoning = delta.optString("reasoning_content").ifEmpty { delta.optString("reasoning") }
                            if (reasoning.isNotEmpty() && reasoning != "null") {
                                writeUiSse(out, JSONObject().put("type", "thinking").put("delta", reasoning))
                            }
                            val text = delta.optString("content")
                            if (text.isNotEmpty() && text != "null") {
                                writeUiSse(out, JSONObject().put("type", "text").put("delta", text))
                            }
                        }
                        chunk.optJSONObject("usage")?.let { u ->
                            writeUiSse(out, JSONObject()
                                .put("type", "usage")
                                .put("input", u.optInt("prompt_tokens", 0))
                                .put("output", u.optInt("completion_tokens", 0)))
                        }
                    }
                    writeUiSse(out, JSONObject().put("type", "done"))
                }

                CustomApiType.ANTHROPIC_NATIVE -> {
                    val anthMsgs = JSONArray()
                    var sysText = ""
                    for (i in 0 until messagesArr.length()) {
                        val m = messagesArr.optJSONObject(i) ?: continue
                        val role = m.optString("role")
                        val content = m.optString("content")
                        if (role == "system") {
                            sysText = if (sysText.isEmpty()) content else "$sysText\n$content"
                        } else if (content.isNotEmpty()) {
                            anthMsgs.put(JSONObject().put("role", if (role == "assistant") "assistant" else "user").put("content", content))
                        }
                    }
                    val payload = JSONObject()
                        .put("model", targetModel)
                        .put("max_tokens", profile.maxOutputTokens.coerceIn(1024, 65536))
                        .put("stream", true)
                        .put("messages", anthMsgs)
                    if (sysText.isNotBlank()) payload.put("system", sysText)
                    val cleanBase = profile.baseUrl.trimEnd('/')
                    val urlStr = when {
                        cleanBase.endsWith("/messages", ignoreCase = true) -> cleanBase
                        cleanBase.endsWith("/v1", ignoreCase = true) -> "$cleanBase/messages"
                        else -> "$cleanBase/v1/messages"
                    }
                    conn = openUpstreamConnection(urlStr).apply {
                        if (profile.apiKey.isNotEmpty()) setRequestProperty("x-api-key", profile.apiKey)
                        setRequestProperty("anthropic-version", "2023-06-01")
                        setRequestProperty("Accept", "text/event-stream")
                    }
                    activeConnections[requestId] = conn
                    conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    if (code !in 200..299) {
                        val errBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                        writeUiSse(out, JSONObject().put("type", "error").put("message", extractUpstreamErrorMessage(errBody).ifBlank { "HTTP $code" }))
                        writeUiSse(out, JSONObject().put("type", "done"))
                        return
                    }
                    val reader = BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        val ev = runCatching { JSONObject(data) }.getOrNull() ?: continue
                        if (ev.optString("type") == "content_block_delta") {
                            val d = ev.optJSONObject("delta") ?: continue
                            when (d.optString("type")) {
                                "thinking_delta" -> d.optString("thinking").takeIf { it.isNotEmpty() }?.let {
                                    writeUiSse(out, JSONObject().put("type", "thinking").put("delta", it))
                                }
                                "text_delta" -> d.optString("text").takeIf { it.isNotEmpty() }?.let {
                                    writeUiSse(out, JSONObject().put("type", "text").put("delta", it))
                                }
                            }
                        }
                    }
                    writeUiSse(out, JSONObject().put("type", "done"))
                }

                CustomApiType.GEMINI_NATIVE -> {
                    val contents = JSONArray()
                    var sysText = ""
                    for (i in 0 until messagesArr.length()) {
                        val m = messagesArr.optJSONObject(i) ?: continue
                        val role = m.optString("role")
                        val content = m.optString("content")
                        if (role == "system") {
                            sysText = if (sysText.isEmpty()) content else "$sysText\n$content"
                        } else if (content.isNotEmpty()) {
                            contents.put(JSONObject()
                                .put("role", if (role == "assistant") "model" else "user")
                                .put("parts", JSONArray().put(JSONObject().put("text", content))))
                        }
                    }
                    val payload = JSONObject().put("contents", contents)
                    if (sysText.isNotBlank()) {
                        payload.put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sysText))))
                    }
                    val cleanBase = profile.baseUrl.trimEnd('/')
                    val apiPrefix = if (cleanBase.contains("/v1beta") || cleanBase.contains("/v1")) cleanBase else "$cleanBase/v1beta"
                    val urlStr = "$apiPrefix/models/$targetModel:streamGenerateContent?alt=sse"
                    conn = openUpstreamConnection(urlStr).apply {
                        if (profile.apiKey.isNotEmpty()) setRequestProperty("x-goog-api-key", profile.apiKey)
                        setRequestProperty("Accept", "text/event-stream")
                    }
                    activeConnections[requestId] = conn
                    conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    if (code !in 200..299) {
                        val errBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                        writeUiSse(out, JSONObject().put("type", "error").put("message", extractUpstreamErrorMessage(errBody).ifBlank { "HTTP $code" }))
                        writeUiSse(out, JSONObject().put("type", "done"))
                        return
                    }
                    val reader = BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (!line.startsWith("data:")) continue
                        val data = line.removePrefix("data:").trim()
                        val ev = runCatching { JSONObject(data) }.getOrNull() ?: continue
                        val parts = ev.optJSONArray("candidates")?.optJSONObject(0)
                            ?.optJSONObject("content")?.optJSONArray("parts") ?: continue
                        for (i in 0 until parts.length()) {
                            val p = parts.optJSONObject(i) ?: continue
                            val txt = p.optString("text")
                            if (txt.isEmpty()) continue
                            val type = if (p.optBoolean("thought", false)) "thinking" else "text"
                            writeUiSse(out, JSONObject().put("type", type).put("delta", txt))
                        }
                    }
                    writeUiSse(out, JSONObject().put("type", "done"))
                }
            }
        } catch (e: Exception) {
            writeUiSse(out, JSONObject().put("type", "error").put("message", e.message ?: "Request failed"))
            writeUiSse(out, JSONObject().put("type", "done"))
        } finally {
            activeConnections.remove(requestId)
            conn?.disconnect()
            writeChunkEnd(out)
        }
    }

    private fun openUpstreamConnection(urlStr: String): HttpURLConnection {
        val proxy = if (context == null || AntigravityCustomApiStore.isLoopbackUrl(urlStr)) {
            Proxy.NO_PROXY
        } else {
            AntigravityProxyManager.getJavaNetProxy(context)
        }
        return (URL(urlStr).openConnection(proxy) as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 300_000
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", "AntigravityAndroid/CustomAPI")
        }
    }

    // ---- 1. Gemini Native Passthrough ----

    private fun forwardGeminiNative(
        profile: CustomApiProfile,
        targetModel: String,
        isStream: Boolean,
        bodyBytes: ByteArray,
        out: OutputStream
    ) {
        val cleanBase = profile.baseUrl.trimEnd('/')
        val apiPrefix = if (cleanBase.contains("/v1beta") || cleanBase.contains("/v1")) cleanBase else "$cleanBase/v1beta"
        val action = if (isStream) "streamGenerateContent?alt=sse" else "generateContent"
        val urlStr = "$apiPrefix/models/$targetModel:$action"
        var conn: HttpURLConnection? = null
        try {
            conn = openUpstreamConnection(urlStr).apply {
                if (profile.apiKey.isNotEmpty()) setRequestProperty("x-goog-api-key", profile.apiKey)
                setRequestProperty("Accept", if (isStream) "text/event-stream" else "application/json")
            }
            conn.outputStream.use { it.write(bodyBytes) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            if (code !in 200..299) {
                val errBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                writeRawHttpResponse(out, code, "application/json", errBody.ifBlank { geminiErrorJson(code, "Upstream HTTP $code") })
                return
            }
            val ct = conn.contentType ?: if (isStream) "text/event-stream; charset=utf-8" else "application/json; charset=utf-8"
            writeChunkedHeader(out, 200, ct)
            val buf = ByteArray(8192)
            stream.use { ins ->
                while (true) {
                    val n = ins.read(buf)
                    if (n <= 0) break
                    writeChunk(out, buf, n)
                }
            }
            writeChunkEnd(out)
        } finally {
            conn?.disconnect()
        }
    }

    // ---- 2. OpenAI-Compatible Bridge (OpenAI, OpenRouter, 9Router, OpenCode, DeepSeek, Groq, Ollama, etc.) ----

    private fun forwardOpenAiCompatible(
        profile: CustomApiProfile,
        targetModel: String,
        isStream: Boolean,
        geminiBodyText: String,
        out: OutputStream
    ) {
        val geminiReq = JSONObject(geminiBodyText)
        val openAiReq = translateGeminiToOpenAiRequest(
            geminiReq = geminiReq,
            targetModel = targetModel,
            stream = isStream,
            sendTools = profile.sendTools,
            maxOutputTokens = profile.maxOutputTokens
        )
        val urlStr = buildOpenAiChatCompletionsUrl(profile.baseUrl)
        var conn: HttpURLConnection? = null
        try {
            conn = openUpstreamConnection(urlStr).apply {
                if (profile.apiKey.isNotEmpty()) {
                    setRequestProperty("Authorization", "Bearer ${profile.apiKey}")
                }
                setRequestProperty("Accept", if (isStream) "text/event-stream" else "application/json")
                // Helpful optional headers for OpenRouter / compatible routers
                if (urlStr.contains("openrouter.ai", ignoreCase = true)) {
                    setRequestProperty("HTTP-Referer", "https://github.com/MasterPieceZez/antigravity-android")
                    setRequestProperty("X-Title", "Antigravity Android")
                }
            }
            conn.outputStream.use { it.write(openAiReq.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            if (code !in 200..299) {
                val errBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val msg = extractUpstreamErrorMessage(errBody).ifBlank { "Upstream OpenAI HTTP $code" }
                writeGeminiError(out, code, msg)
                return
            }

            if (!isStream) {
                val respText = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val geminiResp = translateOpenAiNonStreamToGemini(JSONObject(respText))
                writeJsonResponse(out, 200, geminiResp.toString())
                return
            }

            writeChunkedHeader(out, 200, "text/event-stream; charset=utf-8")
            val pendingToolCalls = LinkedHashMap<Int, ToolCallAccumulator>()
            var lastFinishReason: String? = null
            var lastUsage: JSONObject? = null
            var emittedAnyChunk = false

            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    val rawLine = reader.readLine() ?: break
                    val line = rawLine.trim()
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data.isEmpty()) continue
                    if (data == "[DONE]") break

                    val chunk = runCatching { JSONObject(data) }.getOrNull() ?: continue
                    chunk.optJSONObject("usage")?.let { u ->
                        val p = u.optInt("prompt_tokens", 0)
                        val c = u.optInt("completion_tokens", 0)
                        val t = u.optInt("total_tokens", p + c)
                        lastUsage = JSONObject()
                            .put("promptTokenCount", p)
                            .put("candidatesTokenCount", c)
                            .put("totalTokenCount", t)
                    }
                    val choice = chunk.optJSONArray("choices")?.optJSONObject(0) ?: continue
                    val delta = choice.optJSONObject("delta")
                    val finish = choice.optString("finish_reason").takeIf { it.isNotBlank() && it != "null" }
                    if (finish != null) lastFinishReason = finish

                    val parts = JSONArray()
                    if (delta != null) {
                        val reasoning = delta.optString("reasoning_content")
                            .ifEmpty { delta.optString("reasoning") }
                        if (reasoning.isNotEmpty() && reasoning != "null") {
                            parts.put(JSONObject().put("text", reasoning).put("thought", true))
                        }
                        val content = delta.optString("content")
                        if (content.isNotEmpty() && content != "null") {
                            parts.put(JSONObject().put("text", content))
                        }
                        val tcArr = delta.optJSONArray("tool_calls")
                        if (tcArr != null) {
                            for (i in 0 until tcArr.length()) {
                                val tc = tcArr.optJSONObject(i) ?: continue
                                val idx = tc.optInt("index", i)
                                val acc = pendingToolCalls.getOrPut(idx) { ToolCallAccumulator() }
                                tc.optString("id").takeIf { it.isNotBlank() }?.let { acc.id = it }
                                val fn = tc.optJSONObject("function")
                                if (fn != null) {
                                    fn.optString("name").takeIf { it.isNotBlank() }?.let { acc.name += it }
                                    fn.optString("arguments").takeIf { it.isNotEmpty() }?.let { acc.argsJson.append(it) }
                                }
                            }
                        }
                    }

                    if (parts.length() > 0) {
                        val gChunk = JSONObject().put(
                            "candidates",
                            JSONArray().put(
                                JSONObject().put(
                                    "content",
                                    JSONObject().put("role", "model").put("parts", parts)
                                )
                            )
                        )
                        writeSseChunk(out, gChunk.toString())
                        emittedAnyChunk = true
                    }
                }
            }

            // Emit accumulated tool calls + final STOP frame
            val finalParts = JSONArray()
            for ((_, acc) in pendingToolCalls) {
                if (acc.name.isBlank()) continue
                val parsedArgs = runCatching {
                    val s = acc.argsJson.toString().trim()
                    if (s.isEmpty()) JSONObject() else JSONObject(s)
                }.getOrElse { JSONObject() }
                finalParts.put(
                    JSONObject().put(
                        "functionCall",
                        JSONObject().put("name", acc.name).put("args", parsedArgs)
                    )
                )
            }
            val mappedFinish = mapOpenAiFinishReason(lastFinishReason)
            val finalCandidate = JSONObject().put("finishReason", mappedFinish)
            if (finalParts.length() > 0) {
                finalCandidate.put("content", JSONObject().put("role", "model").put("parts", finalParts))
            } else if (!emittedAnyChunk) {
                finalCandidate.put("content", JSONObject().put("role", "model").put("parts", JSONArray().put(JSONObject().put("text", ""))))
            }
            val finalFrame = JSONObject().put("candidates", JSONArray().put(finalCandidate))
            if (lastUsage != null) finalFrame.put("usageMetadata", lastUsage)
            writeSseChunk(out, finalFrame.toString())
            writeChunkEnd(out)
        } finally {
            conn?.disconnect()
        }
    }

    // ---- 3. Anthropic Native Messages Bridge ----

    private fun forwardAnthropicNative(
        profile: CustomApiProfile,
        targetModel: String,
        isStream: Boolean,
        geminiBodyText: String,
        out: OutputStream
    ) {
        val geminiReq = JSONObject(geminiBodyText)
        val anthropicReq = translateGeminiToAnthropicRequest(
            geminiReq = geminiReq,
            targetModel = targetModel,
            stream = isStream,
            sendTools = profile.sendTools,
            maxOutputTokens = profile.maxOutputTokens
        )
        val cleanBase = profile.baseUrl.trimEnd('/')
        val urlStr = when {
            cleanBase.endsWith("/messages") -> cleanBase
            cleanBase.endsWith("/v1") -> "$cleanBase/messages"
            else -> "$cleanBase/v1/messages"
        }
        var conn: HttpURLConnection? = null
        try {
            conn = openUpstreamConnection(urlStr).apply {
                if (profile.apiKey.isNotEmpty()) setRequestProperty("x-api-key", profile.apiKey)
                setRequestProperty("anthropic-version", "2023-06-01")
                setRequestProperty("Accept", if (isStream) "text/event-stream" else "application/json")
            }
            conn.outputStream.use { it.write(anthropicReq.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            if (code !in 200..299) {
                val errBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                writeGeminiError(out, code, extractUpstreamErrorMessage(errBody).ifBlank { "Anthropic HTTP $code" })
                return
            }

            if (!isStream) {
                val resp = JSONObject(stream.bufferedReader(Charsets.UTF_8).use { it.readText() })
                val parts = JSONArray()
                val content = resp.optJSONArray("content")
                if (content != null) {
                    for (i in 0 until content.length()) {
                        val b = content.optJSONObject(i) ?: continue
                        when (b.optString("type")) {
                            "text" -> parts.put(JSONObject().put("text", b.optString("text")))
                            "thinking" -> parts.put(JSONObject().put("text", b.optString("thinking")).put("thought", true))
                            "tool_use" -> parts.put(
                                JSONObject().put(
                                    "functionCall",
                                    JSONObject()
                                        .put("name", b.optString("name"))
                                        .put("args", b.optJSONObject("input") ?: JSONObject())
                                )
                            )
                        }
                    }
                }
                val gResp = JSONObject().put(
                    "candidates",
                    JSONArray().put(
                        JSONObject()
                            .put("content", JSONObject().put("role", "model").put("parts", parts))
                            .put("finishReason", "STOP")
                    )
                )
                writeJsonResponse(out, 200, gResp.toString())
                return
            }

            writeChunkedHeader(out, 200, "text/event-stream; charset=utf-8")
            val pendingTools = LinkedHashMap<Int, ToolCallAccumulator>()
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    val rawLine = reader.readLine() ?: break
                    val line = rawLine.trim()
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    val ev = runCatching { JSONObject(data) }.getOrNull() ?: continue
                    when (ev.optString("type")) {
                        "content_block_start" -> {
                            val idx = ev.optInt("index", 0)
                            val cb = ev.optJSONObject("content_block")
                            if (cb?.optString("type") == "tool_use") {
                                val acc = pendingTools.getOrPut(idx) { ToolCallAccumulator() }
                                acc.id = cb.optString("id")
                                acc.name = cb.optString("name")
                            }
                        }
                        "content_block_delta" -> {
                            val idx = ev.optInt("index", 0)
                            val delta = ev.optJSONObject("delta") ?: continue
                            when (delta.optString("type")) {
                                "text_delta" -> {
                                    val txt = delta.optString("text")
                                    if (txt.isNotEmpty()) {
                                        val frame = JSONObject().put(
                                            "candidates",
                                            JSONArray().put(
                                                JSONObject().put(
                                                    "content",
                                                    JSONObject().put("role", "model").put("parts", JSONArray().put(JSONObject().put("text", txt)))
                                                )
                                            )
                                        )
                                        writeSseChunk(out, frame.toString())
                                    }
                                }
                                "thinking_delta" -> {
                                    val th = delta.optString("thinking")
                                    if (th.isNotEmpty()) {
                                        val frame = JSONObject().put(
                                            "candidates",
                                            JSONArray().put(
                                                JSONObject().put(
                                                    "content",
                                                    JSONObject().put("role", "model").put("parts", JSONArray().put(JSONObject().put("text", th).put("thought", true)))
                                                )
                                            )
                                        )
                                        writeSseChunk(out, frame.toString())
                                    }
                                }
                                "input_json_delta" -> {
                                    val pj = delta.optString("partial_json")
                                    if (pj.isNotEmpty()) {
                                        pendingTools.getOrPut(idx) { ToolCallAccumulator() }.argsJson.append(pj)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val finalParts = JSONArray()
            for ((_, acc) in pendingTools) {
                if (acc.name.isBlank()) continue
                val args = runCatching {
                    val s = acc.argsJson.toString().trim()
                    if (s.isEmpty()) JSONObject() else JSONObject(s)
                }.getOrElse { JSONObject() }
                finalParts.put(JSONObject().put("functionCall", JSONObject().put("name", acc.name).put("args", args)))
            }
            val finalCand = JSONObject().put("finishReason", "STOP")
            if (finalParts.length() > 0) {
                finalCand.put("content", JSONObject().put("role", "model").put("parts", finalParts))
            }
            writeSseChunk(out, JSONObject().put("candidates", JSONArray().put(finalCand)).toString())
            writeChunkEnd(out)
        } finally {
            conn?.disconnect()
        }
    }

    private class ToolCallAccumulator {
        var id: String = ""
        var name: String = ""
        val argsJson = StringBuilder()
    }

    // ---- HTTP helpers ----

    private fun readAsciiLine(ins: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream()
        while (true) {
            val b = ins.read()
            if (b == -1) return if (baos.size() == 0) null else baos.toString("ISO-8859-1")
            if (b == '\n'.code) break
            if (b != '\r'.code) baos.write(b)
        }
        return baos.toString("ISO-8859-1")
    }

    private fun readRequestBody(ins: BufferedInputStream, headers: Map<String, String>): ByteArray {
        val te = headers["transfer-encoding"].orEmpty().lowercase(Locale.US)
        if (te.contains("chunked")) {
            val out = ByteArrayOutputStream()
            while (true) {
                val sizeLine = readAsciiLine(ins)?.trim()?.substringBefore(';') ?: break
                val chunkSize = sizeLine.toIntOrNull(16) ?: break
                if (chunkSize <= 0) {
                    readAsciiLine(ins)
                    break
                }
                val buf = ByteArray(chunkSize)
                var read = 0
                while (read < chunkSize) {
                    val n = ins.read(buf, read, chunkSize - read)
                    if (n <= 0) break
                    read += n
                }
                out.write(buf, 0, read)
                readAsciiLine(ins) // trailing CRLF
            }
            return out.toByteArray()
        }
        val len = headers["content-length"]?.toIntOrNull() ?: 0
        if (len <= 0) return ByteArray(0)
        val buf = ByteArray(len)
        var offset = 0
        while (offset < len) {
            val n = ins.read(buf, offset, len - offset)
            if (n <= 0) break
            offset += n
        }
        return if (offset == len) buf else buf.copyOf(offset)
    }

    private fun writeChunkedHeader(out: OutputStream, status: Int, contentType: String) {
        val statusText = if (status == 200) "OK" else "Error"
        val hdr = "HTTP/1.1 $status $statusText\r\n" +
            "Content-Type: $contentType\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "Cache-Control: no-cache\r\n" +
            "Connection: close\r\n\r\n"
        out.write(hdr.toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    private fun writeChunk(out: OutputStream, data: ByteArray, len: Int = data.size) {
        if (len <= 0) return
        out.write("${Integer.toHexString(len)}\r\n".toByteArray(Charsets.ISO_8859_1))
        out.write(data, 0, len)
        out.write("\r\n".toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    private fun writeSseChunk(out: OutputStream, json: String) {
        val bytes = "data: $json\n\n".toByteArray(Charsets.UTF_8)
        writeChunk(out, bytes, bytes.size)
    }

    private fun writeChunkEnd(out: OutputStream) {
        out.write("0\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    private fun writeJsonResponse(out: OutputStream, status: Int, json: String) {
        writeRawHttpResponse(out, status, "application/json; charset=utf-8", json)
    }

    private fun writeRawHttpResponse(out: OutputStream, status: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val statusText = if (status in 200..299) "OK" else "Error"
        val hdr = "HTTP/1.1 $status $statusText\r\n" +
            "Content-Type: $contentType\r\n" +
            "Content-Length: ${bytes.size}\r\n" +
            "Connection: close\r\n\r\n"
        out.write(hdr.toByteArray(Charsets.ISO_8859_1))
        out.write(bytes)
        out.flush()
    }

    private fun writeGeminiError(out: OutputStream, code: Int, message: String) {
        writeJsonResponse(out, code, geminiErrorJson(code, message))
    }

    private fun geminiErrorJson(code: Int, message: String): String =
        JSONObject().put(
            "error",
            JSONObject()
                .put("code", code)
                .put("message", message)
                .put("status", if (code == 429) "RESOURCE_EXHAUSTED" else "INTERNAL")
        ).toString()

    companion object {

        internal fun buildOpenAiChatCompletionsUrl(baseUrl: String): String {
            val clean = baseUrl.trimEnd('/')
            return if (clean.endsWith("/chat/completions", ignoreCase = true)) {
                clean
            } else {
                "$clean/chat/completions"
            }
        }

        internal fun extractRequestedModel(pathOnly: String): String {
            val afterModels = pathOnly.substringAfter("/models/", "")
            return afterModels.substringBefore(':').trim()
        }

        private fun extractQueryParam(fullPath: String, key: String): String? {
            val q = fullPath.substringAfter('?', "")
            if (q.isEmpty()) return null
            for (pair in q.split('&')) {
                val kv = pair.split('=', limit = 2)
                if (kv.size == 2 && kv[0] == key) return kv[1]
            }
            return null
        }

        private fun extractUpstreamErrorMessage(body: String): String {
            return runCatching {
                val root = JSONObject(body)
                val err = root.opt("error")
                when (err) {
                    is JSONObject -> err.optString("message").ifBlank { err.toString() }
                    is String -> err
                    else -> root.optString("message")
                }
            }.getOrNull()?.take(300) ?: body.take(240)
        }

        private fun mapOpenAiFinishReason(reason: String?): String = when (reason?.lowercase(Locale.US)) {
            "length" -> "MAX_TOKENS"
            "content_filter" -> "SAFETY"
            else -> "STOP"
        }

        internal fun translateGeminiToOpenAiRequest(
            geminiReq: JSONObject,
            targetModel: String,
            stream: Boolean,
            sendTools: Boolean,
            maxOutputTokens: Int
        ): JSONObject {
            val messages = JSONArray()

            // System instruction
            val sysObj = geminiReq.optJSONObject("systemInstruction")
            val sysParts = sysObj?.optJSONArray("parts")
            if (sysParts != null && sysParts.length() > 0) {
                val sysText = buildString {
                    for (i in 0 until sysParts.length()) {
                        val t = sysParts.optJSONObject(i)?.optString("text").orEmpty()
                        if (t.isNotEmpty()) {
                            if (isNotEmpty()) append('\n')
                            append(t)
                        }
                    }
                }
                if (sysText.isNotBlank()) {
                    messages.put(JSONObject().put("role", "system").put("content", sysText))
                }
            }

            // Track synthetic tool_call IDs in order so functionResponse matches assistant tool_calls
            val pendingCallIdsByName = LinkedHashMap<String, ArrayDeque<String>>()
            var callSeq = 1

            val contents = geminiReq.optJSONArray("contents")
            if (contents != null) {
                for (i in 0 until contents.length()) {
                    val item = contents.optJSONObject(i) ?: continue
                    val roleRaw = item.optString("role", "user").lowercase(Locale.US)
                    val parts = item.optJSONArray("parts") ?: continue

                    if (roleRaw == "model" || roleRaw == "assistant") {
                        val textBuf = StringBuilder()
                        val toolCalls = JSONArray()
                        for (j in 0 until parts.length()) {
                            val p = parts.optJSONObject(j) ?: continue
                            if (p.optBoolean("thought", false)) continue
                            val txt = p.optString("text")
                            if (txt.isNotEmpty()) textBuf.append(txt)
                            val fc = p.optJSONObject("functionCall")
                            if (fc != null) {
                                val name = fc.optString("name").trim()
                                val args = fc.optJSONObject("args") ?: JSONObject()
                                val callId = "call_${callSeq++}"
                                pendingCallIdsByName.getOrPut(name) { ArrayDeque() }.addLast(callId)
                                toolCalls.put(
                                    JSONObject()
                                        .put("id", callId)
                                        .put("type", "function")
                                        .put(
                                            "function",
                                            JSONObject()
                                                .put("name", name)
                                                .put("arguments", args.toString())
                                        )
                                )
                            }
                        }
                        val msg = JSONObject().put("role", "assistant")
                        if (textBuf.isNotEmpty()) {
                            msg.put("content", textBuf.toString())
                        } else if (toolCalls.length() > 0) {
                            msg.put("content", JSONObject.NULL)
                        } else {
                            continue
                        }
                        if (toolCalls.length() > 0) {
                            msg.put("tool_calls", toolCalls)
                        }
                        messages.put(msg)
                    } else {
                        // User message or tool responses
                        val userContentParts = JSONArray()
                        val toolMsgs = mutableListOf<JSONObject>()
                        var hasNonText = false
                        val plainTextBuf = StringBuilder()

                        for (j in 0 until parts.length()) {
                            val p = parts.optJSONObject(j) ?: continue
                            val txt = p.optString("text")
                            if (txt.isNotEmpty()) {
                                plainTextBuf.append(txt)
                                userContentParts.put(JSONObject().put("type", "text").put("text", txt))
                            }
                            val inline = p.optJSONObject("inlineData")
                            if (inline != null) {
                                val mime = inline.optString("mimeType", "image/png")
                                val data = inline.optString("data")
                                if (data.isNotEmpty() && mime.startsWith("image/")) {
                                    hasNonText = true
                                    userContentParts.put(
                                        JSONObject()
                                            .put("type", "image_url")
                                            .put("image_url", JSONObject().put("url", "data:$mime;base64,$data"))
                                    )
                                }
                            }
                            val fr = p.optJSONObject("functionResponse")
                            if (fr != null) {
                                val name = fr.optString("name").trim()
                                val respObj = fr.opt("response")
                                val respStr = when (respObj) {
                                    is JSONObject -> respObj.toString()
                                    is JSONArray -> respObj.toString()
                                    else -> respObj?.toString().orEmpty()
                                }
                                val matchedId = pendingCallIdsByName[name]?.removeFirstOrNull()
                                    ?: "call_${callSeq++}"
                                toolMsgs.add(
                                    JSONObject()
                                        .put("role", "tool")
                                        .put("tool_call_id", matchedId)
                                        .put("name", name)
                                        .put("content", respStr)
                                )
                            }
                        }

                        for (tm in toolMsgs) messages.put(tm)
                        if (hasNonText) {
                            messages.put(JSONObject().put("role", "user").put("content", userContentParts))
                        } else if (plainTextBuf.isNotEmpty()) {
                            messages.put(JSONObject().put("role", "user").put("content", plainTextBuf.toString()))
                        }
                    }
                }
            }

            val out = JSONObject()
                .put("model", targetModel)
                .put("messages", messages)
                .put("stream", stream)

            if (stream) {
                out.put("stream_options", JSONObject().put("include_usage", true))
            }

            val genCfg = geminiReq.optJSONObject("generationConfig")
            val requestedMax = genCfg?.optInt("maxOutputTokens", 0) ?: 0
            val effectiveMax = when {
                requestedMax > 0 -> requestedMax.coerceAtMost(maxOutputTokens)
                else -> maxOutputTokens
            }
            if (effectiveMax > 0) {
                out.put("max_tokens", effectiveMax)
            }
            if (genCfg != null && genCfg.has("temperature")) {
                out.put("temperature", genCfg.optDouble("temperature"))
            }

            if (sendTools) {
                val openAiTools = convertGeminiToolsToOpenAi(geminiReq.optJSONArray("tools"))
                if (openAiTools.length() > 0) {
                    out.put("tools", openAiTools)
                }
            }
            return out
        }

        private val CORE_AGENT_TOOLS = setOf(
            "run_command", "view_file", "write_to_file", "replace_file_content",
            "multi_replace_file_content", "list_dir", "grep_search", "find_by_name",
            "search_web", "read_url_content", "finish", "ask_question"
        )

        internal fun convertGeminiToolsToOpenAi(geminiTools: JSONArray?): JSONArray {
            val all = ArrayList<Pair<String, JSONObject>>()
            if (geminiTools == null) return JSONArray()
            for (i in 0 until geminiTools.length()) {
                val toolObj = geminiTools.optJSONObject(i) ?: continue
                val decls = toolObj.optJSONArray("functionDeclarations") ?: continue
                for (j in 0 until decls.length()) {
                    val fn = decls.optJSONObject(j) ?: continue
                    val name = fn.optString("name").trim()
                    if (name.isEmpty()) continue
                    val rawSchema = fn.optJSONObject("parametersJsonSchema")
                        ?: fn.optJSONObject("parameters")
                        ?: JSONObject().put("type", "object").put("properties", JSONObject())
                    val cleanSchema = normalizeJsonSchema(rawSchema)
                    val fnObj = JSONObject()
                        .put("name", name)
                        .put("description", fn.optString("description").take(260))
                        .put("parameters", cleanSchema)
                    all.add(name to JSONObject().put("type", "function").put("function", fnObj))
                }
            }
            // Trim massive 50+ tool sets down to core coding/agent tools so Groq/OpenRouter/Ollama
            // stay well within TPM/request limits without 413/400 tool payload rejections.
            val selected = if (all.size > 16) {
                val core = all.filter { it.first in CORE_AGENT_TOOLS }
                if (core.isNotEmpty()) core else all.take(16)
            } else {
                all
            }
            val result = JSONArray()
            for ((_, obj) in selected) result.put(obj)
            return result
        }

        internal fun normalizeJsonSchema(src: JSONObject): JSONObject {
            val dst = JSONObject()
            val keys = src.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                if (k == "\$schema") continue
                val v = src.get(k)
                when {
                    k == "type" && v is String -> dst.put(k, v.lowercase(Locale.US))
                    v is JSONObject -> dst.put(k, normalizeJsonSchema(v))
                    v is JSONArray -> {
                        val arr = JSONArray()
                        for (idx in 0 until v.length()) {
                            val item = v.get(idx)
                            arr.put(if (item is JSONObject) normalizeJsonSchema(item) else item)
                        }
                        dst.put(k, arr)
                    }
                    else -> dst.put(k, v)
                }
            }
            if (!dst.has("type") && dst.has("properties")) {
                dst.put("type", "object")
            }
            return dst
        }

        internal fun translateOpenAiNonStreamToGemini(resp: JSONObject): JSONObject {
            val choice = resp.optJSONArray("choices")?.optJSONObject(0)
            val msg = choice?.optJSONObject("message")
            val parts = JSONArray()
            if (msg != null) {
                val reasoning = msg.optString("reasoning_content").ifEmpty { msg.optString("reasoning") }
                if (reasoning.isNotEmpty() && reasoning != "null") {
                    parts.put(JSONObject().put("text", reasoning).put("thought", true))
                }
                val content = msg.optString("content")
                if (content.isNotEmpty() && content != "null") {
                    parts.put(JSONObject().put("text", content))
                }
                val tcs = msg.optJSONArray("tool_calls")
                if (tcs != null) {
                    for (i in 0 until tcs.length()) {
                        val fn = tcs.optJSONObject(i)?.optJSONObject("function") ?: continue
                        val name = fn.optString("name")
                        val args = runCatching { JSONObject(fn.optString("arguments", "{}")) }.getOrElse { JSONObject() }
                        parts.put(JSONObject().put("functionCall", JSONObject().put("name", name).put("args", args)))
                    }
                }
            }
            val candidate = JSONObject()
                .put("content", JSONObject().put("role", "model").put("parts", parts))
                .put("finishReason", mapOpenAiFinishReason(choice?.optString("finish_reason")))
            val out = JSONObject().put("candidates", JSONArray().put(candidate))
            resp.optJSONObject("usage")?.let { u ->
                out.put(
                    "usageMetadata",
                    JSONObject()
                        .put("promptTokenCount", u.optInt("prompt_tokens", 0))
                        .put("candidatesTokenCount", u.optInt("completion_tokens", 0))
                        .put("totalTokenCount", u.optInt("total_tokens", 0))
                )
            }
            return out
        }

        internal fun translateGeminiToAnthropicRequest(
            geminiReq: JSONObject,
            targetModel: String,
            stream: Boolean,
            sendTools: Boolean,
            maxOutputTokens: Int
        ): JSONObject {
            val out = JSONObject()
                .put("model", targetModel)
                .put("max_tokens", maxOutputTokens.coerceIn(1024, 65536))
                .put("stream", stream)

            val sysParts = geminiReq.optJSONObject("systemInstruction")?.optJSONArray("parts")
            if (sysParts != null && sysParts.length() > 0) {
                val sysText = buildString {
                    for (i in 0 until sysParts.length()) {
                        val t = sysParts.optJSONObject(i)?.optString("text").orEmpty()
                        if (t.isNotEmpty()) {
                            if (isNotEmpty()) append('\n')
                            append(t)
                        }
                    }
                }
                if (sysText.isNotBlank()) out.put("system", sysText)
            }

            val messages = JSONArray()
            val pendingCallIdsByName = LinkedHashMap<String, ArrayDeque<String>>()
            var callSeq = 1
            val contents = geminiReq.optJSONArray("contents")
            if (contents != null) {
                for (i in 0 until contents.length()) {
                    val item = contents.optJSONObject(i) ?: continue
                    val role = if (item.optString("role").equals("model", true)) "assistant" else "user"
                    val parts = item.optJSONArray("parts") ?: continue
                    val blocks = JSONArray()
                    for (j in 0 until parts.length()) {
                        val p = parts.optJSONObject(j) ?: continue
                        if (p.optBoolean("thought", false)) continue
                        val txt = p.optString("text")
                        if (txt.isNotEmpty()) blocks.put(JSONObject().put("type", "text").put("text", txt))
                        val inline = p.optJSONObject("inlineData")
                        if (inline != null && inline.optString("mimeType").startsWith("image/")) {
                            blocks.put(
                                JSONObject()
                                    .put("type", "image")
                                    .put(
                                        "source",
                                        JSONObject()
                                            .put("type", "base64")
                                            .put("media_type", inline.optString("mimeType"))
                                            .put("data", inline.optString("data"))
                                    )
                            )
                        }
                        val fc = p.optJSONObject("functionCall")
                        if (fc != null) {
                            val name = fc.optString("name")
                            val id = "toolu_${callSeq++}"
                            pendingCallIdsByName.getOrPut(name) { ArrayDeque() }.addLast(id)
                            blocks.put(
                                JSONObject()
                                    .put("type", "tool_use")
                                    .put("id", id)
                                    .put("name", name)
                                    .put("input", fc.optJSONObject("args") ?: JSONObject())
                            )
                        }
                        val fr = p.optJSONObject("functionResponse")
                        if (fr != null) {
                            val name = fr.optString("name")
                            val id = pendingCallIdsByName[name]?.removeFirstOrNull() ?: "toolu_${callSeq++}"
                            blocks.put(
                                JSONObject()
                                    .put("type", "tool_result")
                                    .put("tool_use_id", id)
                                    .put("content", fr.opt("response")?.toString().orEmpty())
                            )
                        }
                    }
                    if (blocks.length() > 0) {
                        messages.put(JSONObject().put("role", role).put("content", blocks))
                    }
                }
            }
            out.put("messages", messages)

            if (sendTools) {
                val toolsArr = JSONArray()
                val geminiTools = geminiReq.optJSONArray("tools")
                if (geminiTools != null) {
                    for (i in 0 until geminiTools.length()) {
                        val decls = geminiTools.optJSONObject(i)?.optJSONArray("functionDeclarations") ?: continue
                        for (j in 0 until decls.length()) {
                            val fn = decls.optJSONObject(j) ?: continue
                            val name = fn.optString("name").trim()
                            if (name.isEmpty()) continue
                            val rawSchema = fn.optJSONObject("parametersJsonSchema")
                                ?: fn.optJSONObject("parameters")
                                ?: JSONObject().put("type", "object").put("properties", JSONObject())
                            toolsArr.put(
                                JSONObject()
                                    .put("name", name)
                                    .put("description", fn.optString("description"))
                                    .put("input_schema", normalizeJsonSchema(rawSchema))
                            )
                        }
                    }
                }
                if (toolsArr.length() > 0) out.put("tools", toolsArr)
            }
            return out
        }
    }
}
