package com.termux.app

import android.content.Context
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Loopback-only (`127.0.0.1:4402`) universal Cloud Code & Gemini API adapter that sits underneath
 * the real Antigravity Hub (`CLOUD_CODE_URL=http://127.0.0.1:4402`,
 * `USER_INFO_OVERRIDE_URL=http://127.0.0.1:4402/userinfo`, `GOOGLE_GEMINI_BASE_URL=http://127.0.0.1:4402`)
 * and routes all model catalog & inference calls to:
 * - Any OpenAI-Compatible API (OpenAI, OpenRouter, 9Router, OpenCode, Groq, DeepSeek, xAI, Ollama, vLLM, etc.)
 * - Anthropic Native Messages API
 * - Gemini Native API / Custom Gemini reverse proxies
 *
 * Keeps 100% real Antigravity Hub UI, tools, and conversations while requiring zero Google account.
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
    @Volatile
    private var cachedModelsKey: String = ""
    @Volatile
    private var cachedModelsAtMs: Long = 0L
    @Volatile
    private var cachedModelsList: List<String> = emptyList()
    @Volatile
    private var lastBindError: String? = null
    private val recentTraceLock = Any()
    private val recentTrace = ArrayDeque<String>(24)

    fun isListening(): Boolean = running.get() && serverSocket?.isClosed == false

    fun getBoundPort(): Int = serverSocket?.localPort ?: port

    fun getDiagnosticsSummary(): String {
        val trace = synchronized(recentTraceLock) { recentTrace.joinToString("; ") }
        val err = lastBindError
        return buildString {
            append("listening=").append(isListening()).append(" port=").append(getBoundPort())
            if (!err.isNullOrBlank()) append(" bindErr=").append(err)
            if (trace.isNotBlank()) append(" recent=[").append(trace).append("]")
        }
    }

    private fun recordTrace(entry: String) {
        synchronized(recentTraceLock) {
            if (recentTrace.size >= 20) recentTrace.removeFirst()
            recentTrace.addLast(entry)
        }
    }

    fun start() {
        if (!running.compareAndSet(false, true)) return
        lastBindError = null
        acceptThread = Thread({
            try {
                var bound: ServerSocket? = null
                var bindErr: Exception? = null
                for (attempt in 0 until 6) {
                    if (!running.get()) break
                    try {
                        val ss = ServerSocket()
                        ss.reuseAddress = true
                        ss.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 32)
                        bound = ss
                        break
                    } catch (e: Exception) {
                        bindErr = e
                        try { Thread.sleep(120L) } catch (_: InterruptedException) { break }
                    }
                }
                val ss = bound
                if (ss == null) {
                    lastBindError = bindErr?.message ?: "bind failed"
                    return@Thread
                }
                serverSocket = ss
                recordTrace("BOUND:${ss.localPort}")
                while (running.get() && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: Exception) {
                        if (!running.get()) break else continue
                    }
                    pool.execute { handleClient(client) }
                }
            } catch (e: Exception) {
                lastBindError = e.message ?: e.javaClass.simpleName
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

            // Auth check: accept Bearer ya29.agy-byok-<token> (from agy --hub CLOUD_CODE_URL)
            // OR x-goog-api-key / ?key= (from agy CLI GOOGLE_GEMINI_BASE_URL)
            val expectedToken = tokenProvider()
            val headerKey = headers["x-goog-api-key"].orEmpty()
            val queryKey = extractQueryParam(fullPath, "key").orEmpty()
            val authBearer = headers["authorization"].orEmpty()
                .takeIf { it.startsWith("Bearer ", ignoreCase = true) }
                ?.substring(7)?.trim().orEmpty()
            val expectedByokBearer = "${AntigravityCustomApiStore.BYOK_TOKEN_PREFIX}$expectedToken"
            val authorized = expectedToken.isEmpty() ||
                headerKey == expectedToken ||
                queryKey == expectedToken ||
                authBearer == expectedToken ||
                authBearer == expectedByokBearer
            if (!authorized) {
                recordTrace("$method ${fullPath.substringBefore('?')} -> 401")
                writeGeminiError(out, 401, "Unauthorized local custom API bridge request")
                return
            }

            val pathOnly = fullPath.substringBefore('?')
            recordTrace("$method $pathOnly")
            val bodyBytes = if (method == "POST" || method == "PUT") readRequestBody(ins, headers) else ByteArray(0)
            val bodyText = String(bodyBytes, Charsets.UTF_8)

            val profile = profileProvider()
            if (profile == null) {
                writeGeminiError(out, 503, "No active Custom API profile configured in Antigravity Control Center")
                return
            }

            // Real Antigravity Hub Cloud Code endpoints (CLOUD_CODE_URL + USER_INFO_OVERRIDE_URL)
            if (method == "GET" && pathOnly.contains("/userinfo")) {
                val safeEmail = "${profile.name.lowercase(Locale.US).replace(Regex("[^a-z0-9._-]"), "").ifEmpty { "custom" }}@custom.api"
                val uiJson = JSONObject()
                    .put("email", safeEmail)
                    .put("name", "${profile.name} (Custom API)")
                    .put("id", "agy-byok-local")
                writeJsonResponse(out, 200, uiJson.toString())
                return
            }

            if (pathOnly.startsWith("/v1internal")) {
                handleV1InternalCloudCode(method, pathOnly, fullPath, bodyText, profile, out)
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
                CustomApiType.GEMINI_NATIVE -> forwardGeminiNative(profile, targetModel, isStream, bodyBytes, out, wrapV1Internal = false)
                CustomApiType.OPENAI_COMPATIBLE -> forwardOpenAiCompatible(profile, targetModel, isStream, bodyText, out, wrapV1Internal = false)
                CustomApiType.ANTHROPIC_NATIVE -> forwardAnthropicNative(profile, targetModel, isStream, bodyText, out, wrapV1Internal = false)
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

    // ---- Real Antigravity Hub Cloud Code (/v1internal:*) Endpoints ----

    private fun handleV1InternalCloudCode(
        method: String,
        pathOnly: String,
        fullPath: String,
        bodyText: String,
        profile: CustomApiProfile,
        out: OutputStream
    ) {
        when {
            pathOnly.endsWith(":loadCodeAssist") -> {
                val resp = JSONObject()
                    .put("cloudaicompanionProject", "local-byok-project")
                    .put(
                        "currentTier",
                        JSONObject()
                            .put("id", "standard-tier")
                            .put("name", "${profile.name} (Custom API)")
                            .put("userDefinedCloudaicompanionProject", true)
                    )
                    .put(
                        "paidTier",
                        JSONObject()
                            .put("id", "g1-pro-tier")
                            .put("name", "${profile.name} (Custom API)")
                    )
                writeJsonResponse(out, 200, resp.toString())
            }

            pathOnly.endsWith(":fetchAvailableModels") -> {
                writeJsonResponse(out, 200, buildFetchAvailableModelsPayload(profile).toString())
            }

            pathOnly.endsWith(":countTokens") -> {
                val approx = (bodyText.length / 4).coerceAtLeast(1)
                writeJsonResponse(out, 200, """{"totalTokens":$approx}""")
            }

            pathOnly.endsWith(":streamGenerateContent") || pathOnly.endsWith(":generateContent") -> {
                val isStream = pathOnly.endsWith(":streamGenerateContent") || fullPath.contains("alt=sse")
                val outer = runCatching { JSONObject(bodyText) }.getOrElse { JSONObject() }
                val innerReq = outer.optJSONObject("request") ?: outer
                val innerText = innerReq.toString()
                val reqId = outer.optString("requestId", "")
                val outerModel = outer.optString("model", "").trim()
                val isCheckpoint = reqId.startsWith("checkpoint/", ignoreCase = true) || outerModel == "fast-title"
                val targetModel = when {
                    isCheckpoint && profile.fastModelId.isNotBlank() -> profile.fastModelId
                    isCheckpoint -> profile.modelId
                    outerModel.isNotEmpty() && !outerModel.startsWith("gemini-4-", ignoreCase = true) -> outerModel
                    else -> profile.modelId
                }
                when (profile.apiType) {
                    CustomApiType.GEMINI_NATIVE -> forwardGeminiNative(
                        profile, targetModel, isStream, innerText.toByteArray(Charsets.UTF_8), out, wrapV1Internal = true
                    )
                    CustomApiType.OPENAI_COMPATIBLE -> forwardOpenAiCompatible(
                        profile, targetModel, isStream, innerText, out, wrapV1Internal = true
                    )
                    CustomApiType.ANTHROPIC_NATIVE -> forwardAnthropicNative(
                        profile, targetModel, isStream, innerText, out, wrapV1Internal = true
                    )
                }
            }

            else -> {
                // fetchUserInfo, listExperiments, fetchAdminControls, writeTrajectoryAcls, buildWithGooglePlugins, etc.
                writeJsonResponse(out, 200, "{}")
            }
        }
    }

    internal fun buildFetchAvailableModelsPayload(profile: CustomApiProfile): JSONObject {
        val cacheKey = "${profile.id}|${profile.apiType.slug}|${profile.baseUrl}|${profile.apiKey.hashCode()}|${profile.modelId}"
        val now = System.currentTimeMillis()
        val fetched = if (cacheKey == cachedModelsKey && (now - cachedModelsAtMs) < 60_000L && cachedModelsList.isNotEmpty()) {
            cachedModelsList
        } else {
            val remote = if (context != null) {
                runBlocking {
                    AntigravityCustomApiStore.fetchAvailableModels(
                        context = context,
                        apiType = profile.apiType,
                        rawBaseUrl = profile.baseUrl,
                        apiKey = profile.apiKey,
                        connectTimeoutMs = 4_000,
                        readTimeoutMs = 6_000
                    )
                }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val merged = LinkedHashSet<String>()
            if (profile.modelId.isNotBlank()) merged.add(profile.modelId)
            if (profile.fastModelId.isNotBlank()) merged.add(profile.fastModelId)
            for (m in remote) {
                if (isChatCapableModelId(m)) merged.add(m)
            }
            val list = merged.toList()
            cachedModelsKey = cacheKey
            cachedModelsAtMs = now
            cachedModelsList = list
            list
        }

        // Valid MODEL_PLACEHOLDER_M* slots in agy (reserving M50 for fast-title generation)
        val slots = buildList {
            add("MODEL_PLACEHOLDER_M37")
            add("MODEL_PLACEHOLDER_M36")
            add("MODEL_PLACEHOLDER_M35")
            for (i in 34 downTo 1) add("MODEL_PLACEHOLDER_M$i")
            for (i in 38..49) add("MODEL_PLACEHOLDER_M$i")
            for (i in 51..59) add("MODEL_PLACEHOLDER_M$i")
        }

        val modelsMap = JSONObject()
        val orderedIds = JSONArray()
        val cap = minOf(fetched.size, slots.size)
        for (i in 0 until cap) {
            val mid = fetched[i]
            modelsMap.put(
                mid,
                JSONObject()
                    .put("displayName", mid)
                    .put("supportsImages", true)
                    .put("supportsThinking", true)
                    .put("maxTokens", 131072)
                    .put("maxOutputTokens", profile.maxOutputTokens.coerceIn(1024, 65536))
                    .put("model", slots[i])
                    .put("apiProvider", "API_PROVIDER_GOOGLE_GEMINI")
                    .put("recommended", true)
                    .put("quotaInfo", JSONObject().put("remainingFraction", 1.0))
            )
            orderedIds.put(mid)
        }

        // Dedicated internal fast-title slot (MODEL_PLACEHOLDER_M50) so Hub conversation titling succeeds cleanly
        modelsMap.put(
            "fast-title",
            JSONObject()
                .put("displayName", "Fast Title")
                .put("maxTokens", 32768)
                .put("maxOutputTokens", 1024)
                .put("model", "MODEL_PLACEHOLDER_M50")
                .put("apiProvider", "API_PROVIDER_GOOGLE_GEMINI")
                .put("quotaInfo", JSONObject().put("remainingFraction", 1.0))
        )

        val defaultId = fetched.firstOrNull().orEmpty().ifBlank { profile.modelId }
        return JSONObject()
            .put("models", modelsMap)
            .put("defaultAgentModelId", defaultId)
            .put(
                "agentModelSorts",
                JSONArray().put(
                    JSONObject()
                        .put("displayName", "Recommended")
                        .put("groups", JSONArray().put(JSONObject().put("modelIds", orderedIds)))
                )
            )
    }

    internal fun isChatCapableModelId(rawId: String): Boolean {
        val s = rawId.lowercase(Locale.US)
        val nonChatNeedles = listOf(
            "whisper", "orpheus", "prompt-guard", "safeguard", "tts-", "-tts",
            "dall-e", "gpt-image", "-image", "image-gen", "imagen", "veo-", "sora",
            "lyria", "embedding", "text-embed", "moderation", "audio-preview",
            "gpt-audio", "realtime", "transcribe", "aqa", "robotics",
            "gemini-decision", "rerank", "bge-"
        )
        return nonChatNeedles.none { s.contains(it) }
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

    private fun wrapIfNeeded(obj: JSONObject, wrapV1Internal: Boolean): String =
        if (wrapV1Internal) JSONObject().put("response", obj).toString() else obj.toString()

    // ---- 1. Gemini Native Passthrough ----

    private fun forwardGeminiNative(
        profile: CustomApiProfile,
        targetModel: String,
        isStream: Boolean,
        bodyBytes: ByteArray,
        out: OutputStream,
        wrapV1Internal: Boolean = false
    ) {
        val cleanBase = profile.baseUrl.trimEnd('/')
        val apiPrefix = if (cleanBase.contains("/v1beta") || cleanBase.contains("/v1")) cleanBase else "$cleanBase/v1beta"
        val action = if (isStream) "streamGenerateContent?alt=sse" else "generateContent"
        val urlStr = "$apiPrefix/models/$targetModel:$action"
        var conn: HttpURLConnection? = null
        try {
            val sanitizedBytes = sanitizeGeminiNativeRequest(bodyBytes, profile, targetModel)
            conn = openUpstreamConnection(urlStr).apply {
                if (profile.apiKey.isNotEmpty()) setRequestProperty("x-goog-api-key", profile.apiKey)
                setRequestProperty("Accept", if (isStream) "text/event-stream" else "application/json")
            }
            conn.outputStream.use { it.write(sanitizedBytes) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            if (code !in 200..299) {
                val errBody = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                writeRawHttpResponse(out, code, "application/json", errBody.ifBlank { geminiErrorJson(code, "Upstream HTTP $code") })
                return
            }
            if (!wrapV1Internal) {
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
                return
            }
            if (!isStream) {
                val txt = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val wrapped = runCatching { JSONObject().put("response", JSONObject(txt)).toString() }.getOrDefault(txt)
                writeJsonResponse(out, 200, wrapped)
                return
            }
            writeChunkedHeader(out, 200, "text/event-stream; charset=utf-8")
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("data:")) continue
                    val data = trimmed.removePrefix("data:").trim()
                    if (data.isEmpty() || data == "[DONE]") continue
                    val parsed = runCatching { JSONObject(data) }.getOrNull() ?: continue
                    writeSseChunk(out, JSONObject().put("response", parsed).toString())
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
        out: OutputStream,
        wrapV1Internal: Boolean = false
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
                writeJsonResponse(out, 200, wrapIfNeeded(geminiResp, wrapV1Internal))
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
                        writeSseChunk(out, wrapIfNeeded(gChunk, wrapV1Internal))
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
            writeSseChunk(out, wrapIfNeeded(finalFrame, wrapV1Internal))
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
        out: OutputStream,
        wrapV1Internal: Boolean = false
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
                writeJsonResponse(out, 200, wrapIfNeeded(gResp, wrapV1Internal))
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
                                        writeSseChunk(out, wrapIfNeeded(frame, wrapV1Internal))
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
                                        writeSseChunk(out, wrapIfNeeded(frame, wrapV1Internal))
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
            writeSseChunk(out, wrapIfNeeded(JSONObject().put("candidates", JSONArray().put(finalCand)), wrapV1Internal))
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

        internal fun sanitizeGeminiNativeRequest(
            rawBytes: ByteArray,
            profile: CustomApiProfile,
            targetModel: String
        ): ByteArray {
            val text = String(rawBytes, Charsets.UTF_8)
            val root = runCatching { JSONObject(text) }.getOrNull() ?: return rawBytes

            // Strip Cloud Code / Vertex-internal keys that public generativelanguage.googleapis.com rejects (HTTP 400 INVALID_ARGUMENT)
            for (k in listOf("sessionId", "session_id", "labels", "model", "project", "requestId", "userAgent", "requestType")) {
                root.remove(k)
            }

            // Public Gemini API expects systemInstruction without a "role" field
            root.optJSONObject("systemInstruction")?.remove("role")

            // Fix invalid thinkingConfig combinations (e.g. includeThoughts=true with thinkingBudget=0,
            // or thinkingConfig on -lite / non-thinking models which triggers 400 INVALID_ARGUMENT)
            val genCfg = root.optJSONObject("generationConfig")
            val tc = genCfg?.optJSONObject("thinkingConfig")
            if (tc != null) {
                val lowerModel = targetModel.lowercase(Locale.US)
                val isLiteOrNonThinking = lowerModel.contains("-lite") || lowerModel.contains("2.0-flash")
                val hasBudget = tc.has("thinkingBudget")
                val budget = tc.optInt("thinkingBudget", -1)
                val hasLevel = tc.optString("thinkingLevel", "").isNotBlank()
                when {
                    isLiteOrNonThinking -> genCfg.remove("thinkingConfig")
                    hasBudget && budget <= 0 && !hasLevel -> genCfg.remove("thinkingConfig")
                    hasBudget && budget <= 0 -> tc.remove("includeThoughts")
                }
            }

            if (!profile.sendTools) {
                root.remove("tools")
                root.remove("toolConfig")
            }
            return root.toString().toByteArray(Charsets.UTF_8)
        }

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
            "run_command", "read_file", "write_file", "edit_file",
            "search_web", "ask_question", "manage_task", "schedule",
            "view_file", "write_to_file", "replace_file_content",
            "multi_replace_file_content", "list_dir", "grep_search",
            "find_by_name", "read_url_content", "finish"
        )

        private val JSON_SCHEMA_INT_KEYWORDS = setOf(
            "minLength", "maxLength", "minItems", "maxItems", "minProperties", "maxProperties"
        )
        private val JSON_SCHEMA_NUM_KEYWORDS = setOf(
            "minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum", "multipleOf"
        )
        private val JSON_SCHEMA_STRIP_KEYWORDS = setOf(
            "\$schema", "\$id", "nullable", "propertyOrdering", "example"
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
                if (k in JSON_SCHEMA_STRIP_KEYWORDS) continue
                val v = src.get(k)
                when {
                    k == "type" && v is String -> {
                        val lower = v.lowercase(Locale.US)
                        if (lower != "type_unspecified") dst.put(k, lower)
                    }
                    k in JSON_SCHEMA_INT_KEYWORDS -> {
                        val parsed = when (v) {
                            is Number -> v.toLong()
                            is String -> v.trim().toLongOrNull()
                            else -> null
                        }
                        if (parsed != null && parsed >= 0L) dst.put(k, parsed)
                    }
                    k in JSON_SCHEMA_NUM_KEYWORDS -> {
                        val parsed = when (v) {
                            is Number -> v.toDouble()
                            is String -> v.trim().toDoubleOrNull()
                            else -> null
                        }
                        if (parsed != null && parsed.isFinite()) dst.put(k, parsed)
                    }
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
            if (dst.optString("type") == "object" && !dst.has("properties")) {
                dst.put("properties", JSONObject())
            }
            if (dst.optString("type") == "array" && !dst.has("items")) {
                dst.put("items", JSONObject().put("type", "string"))
            }
            // Filter required keys to only properties that actually exist in this object schema
            val propsObj = dst.optJSONObject("properties")
            val reqArr = dst.optJSONArray("required")
            if (propsObj != null && reqArr != null) {
                val validReq = JSONArray()
                for (i in 0 until reqArr.length()) {
                    val rk = reqArr.optString(i)
                    if (rk.isNotEmpty() && propsObj.has(rk)) validReq.put(rk)
                }
                if (validReq.length() > 0) dst.put("required", validReq) else dst.remove("required")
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
