package com.termux.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.ServerSocket
import java.net.URL

@RunWith(RobolectricTestRunner::class)
class AntigravityCustomApiTest {

    @Test
    fun geminiToOpenAi_translatesSystemToolsImagesAndToolRoundtrip() {
        val geminiReq = JSONObject("""
            {
              "systemInstruction": { "parts": [ { "text": "You are an agent." } ] },
              "contents": [
                {
                  "role": "user",
                  "parts": [
                    { "text": "Check this screenshot" },
                    { "inlineData": { "mimeType": "image/png", "data": "iVBORw0KGgo=" } }
                  ]
                },
                {
                  "role": "model",
                  "parts": [
                    { "text": "thinking...", "thought": true },
                    { "functionCall": { "name": "read_file", "args": { "path": "README.md" } } }
                  ]
                },
                {
                  "role": "user",
                  "parts": [
                    { "functionResponse": { "name": "read_file", "response": { "content": "Hello" } } }
                  ]
                }
              ],
              "tools": [
                {
                  "functionDeclarations": [
                    {
                      "name": "read_file",
                      "description": "Reads a file",
                      "parametersJsonSchema": {
                        "${'$'}schema": "https://json-schema.org/draft/2020-12/schema",
                        "type": "OBJECT",
                        "properties": {
                          "path": { "type": "STRING" }
                        },
                        "required": ["path"]
                      }
                    }
                  ]
                }
              ],
              "generationConfig": { "temperature": 0.2, "maxOutputTokens": 4096 }
            }
        """.trimIndent())

        val openAi = CustomApiBridgeServer.translateGeminiToOpenAiRequest(
            geminiReq = geminiReq,
            targetModel = "claude-sonnet-4-5",
            stream = true,
            sendTools = true,
            maxOutputTokens = 16384
        )

        assertEquals("claude-sonnet-4-5", openAi.getString("model"))
        assertTrue(openAi.getBoolean("stream"))
        assertEquals(4096, openAi.getInt("max_tokens"))

        val msgs = openAi.getJSONArray("messages")
        assertEquals("system", msgs.getJSONObject(0).getString("role"))
        assertEquals("You are an agent.", msgs.getJSONObject(0).getString("content"))

        // User multimodal message
        val userParts = msgs.getJSONObject(1).getJSONArray("content")
        assertEquals("text", userParts.getJSONObject(0).getString("type"))
        assertEquals("image_url", userParts.getJSONObject(1).getString("type"))
        assertTrue(userParts.getJSONObject(1).getJSONObject("image_url").getString("url").startsWith("data:image/png;base64,"))

        // Assistant tool_calls + matching tool response ID
        val assistantMsg = msgs.getJSONObject(2)
        assertEquals("assistant", assistantMsg.getString("role"))
        val tcId = assistantMsg.getJSONArray("tool_calls").getJSONObject(0).getString("id")
        val toolMsg = msgs.getJSONObject(3)
        assertEquals("tool", toolMsg.getString("role"))
        assertEquals(tcId, toolMsg.getString("tool_call_id"))

        // Tool schema normalized ($schema stripped, types lowercased)
        val fnSchema = openAi.getJSONArray("tools").getJSONObject(0)
            .getJSONObject("function").getJSONObject("parameters")
        assertFalse(fnSchema.has("\$schema"))
        assertEquals("object", fnSchema.getString("type"))
        assertEquals("string", fnSchema.getJSONObject("properties").getJSONObject("path").getString("type"))
    }

    @Test
    fun openAiNonStreamToGemini_mapsReasoningTextToolCallsAndUsage() {
        val resp = JSONObject("""
            {
              "choices": [
                {
                  "finish_reason": "tool_calls",
                  "message": {
                    "role": "assistant",
                    "reasoning_content": "Let me inspect the directory.",
                    "content": "Checking now.",
                    "tool_calls": [
                      {
                        "id": "call_1",
                        "type": "function",
                        "function": { "name": "list_dir", "arguments": "{\"path\":\".\"}" }
                      }
                    ]
                  }
                }
              ],
              "usage": { "prompt_tokens": 120, "completion_tokens": 45, "total_tokens": 165 }
            }
        """.trimIndent())

        val gemini = CustomApiBridgeServer.translateOpenAiNonStreamToGemini(resp)
        val parts = gemini.getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
        assertEquals(3, parts.length())
        assertTrue(parts.getJSONObject(0).getBoolean("thought"))
        assertEquals("Let me inspect the directory.", parts.getJSONObject(0).getString("text"))
        assertEquals("Checking now.", parts.getJSONObject(1).getString("text"))
        val fc = parts.getJSONObject(2).getJSONObject("functionCall")
        assertEquals("list_dir", fc.getString("name"))
        assertEquals(".", fc.getJSONObject("args").getString("path"))
        assertEquals(165, gemini.getJSONObject("usageMetadata").getInt("totalTokenCount"))
    }

    @Test
    fun geminiToAnthropic_translatesSystemToolsAndRoundtrip() {
        val geminiReq = JSONObject("""
            {
              "systemInstruction": { "parts": [ { "text": "Be concise." } ] },
              "contents": [
                { "role": "user", "parts": [ { "text": "Hi" } ] },
                { "role": "model", "parts": [ { "functionCall": { "name": "ping", "args": { "host": "1.1.1.1" } } } ] },
                { "role": "user", "parts": [ { "functionResponse": { "name": "ping", "response": { "ms": 12 } } } ] }
              ],
              "tools": [
                {
                  "functionDeclarations": [
                    {
                      "name": "ping",
                      "description": "Ping host",
                      "parametersJsonSchema": { "type": "OBJECT", "properties": { "host": { "type": "STRING" } } }
                    }
                  ]
                }
              ]
            }
        """.trimIndent())

        val anth = CustomApiBridgeServer.translateGeminiToAnthropicRequest(
            geminiReq = geminiReq,
            targetModel = "claude-sonnet-4-20250514",
            stream = true,
            sendTools = true,
            maxOutputTokens = 8192
        )
        assertEquals("Be concise.", anth.getString("system"))
        val msgs = anth.getJSONArray("messages")
        val toolUseId = msgs.getJSONObject(1).getJSONArray("content").getJSONObject(0).getString("id")
        val toolRes = msgs.getJSONObject(2).getJSONArray("content").getJSONObject(0)
        assertEquals("tool_result", toolRes.getString("type"))
        assertEquals(toolUseId, toolRes.getString("tool_use_id"))
        assertEquals("object", anth.getJSONArray("tools").getJSONObject(0).getJSONObject("input_schema").getString("type"))
    }

    @Test
    fun parseModelsListResponse_supportsOpenAiGeminiAndRawArrays() {
        val openAiJson = """{"object":"list","data":[{"id":"gpt-4.1"},{"id":"deepseek-chat"}]}"""
        assertEquals(
            listOf("deepseek-chat", "gpt-4.1"),
            AntigravityCustomApiStore.parseModelsListResponse(CustomApiType.OPENAI_COMPATIBLE, openAiJson)
        )

        val geminiJson = """{"models":[{"name":"models/gemini-2.5-pro"},{"name":"models/gemini-2.5-flash"}]}"""
        assertEquals(
            listOf("gemini-2.5-flash", "gemini-2.5-pro"),
            AntigravityCustomApiStore.parseModelsListResponse(CustomApiType.GEMINI_NATIVE, geminiJson)
        )

        val rawArr = """["big-pickle","claude-sonnet-4-5"]"""
        assertEquals(
            listOf("big-pickle", "claude-sonnet-4-5"),
            AntigravityCustomApiStore.parseModelsListResponse(CustomApiType.OPENAI_COMPATIBLE, rawArr)
        )
    }

    @Test
    fun storeAndSettingsSync_persistsEncryptedProfileAndTogglesModelProviderCleanly() {
        val ctx = RuntimeEnvironment.getApplication()
        val tmpHome = File.createTempFile("agy_home_test", "").apply {
            delete()
            mkdirs()
        }
        try {
            val cfgDir = File(tmpHome, ".gemini/antigravity-cli").apply { mkdirs() }
            val settingsFile = File(cfgDir, "settings.json")
            // Legacy beta wrote "modelProvider":"gemini"; syncAgySettingsFile must clean it up
            // without touching any other user settings so agy --hub stays in Cloud Code mode.
            settingsFile.writeText("""{"theme":"dark","customFlag":true,"modelProvider":"gemini"}""")

            val saved = AntigravityCustomApiStore.saveProfile(
                ctx,
                CustomApiProfile(
                    id = "",
                    name = "9Router Local",
                    apiType = CustomApiType.OPENAI_COMPATIBLE,
                    baseUrl = "http://127.0.0.1:20128/v1/",
                    apiKey = "sk-test-secret-1234567890abcdef",
                    modelId = "claude-sonnet-4-5"
                )
            ).getOrThrow()

            assertEquals("http://127.0.0.1:20128/v1", saved.baseUrl)
            AntigravityCustomApiStore.setEnabled(ctx, true)
            AntigravityCustomApiStore.syncAgySettingsFile(ctx, tmpHome)

            val cleanedJson = JSONObject(settingsFile.readText())
            assertFalse("Legacy modelProvider=gemini must be removed for Cloud Code mode", cleanedJson.has("modelProvider"))
            assertEquals("dark", cleanedJson.getString("theme"))
            assertTrue(cleanedJson.getBoolean("customFlag"))

            val env = LinkedHashMap<String, String>()
            env["GEMINI_API_KEY"] = "stale-key"
            AntigravityCustomApiStore.applyHubEnvOverrides(ctx, env)
            assertEquals("http://127.0.0.1:${AntigravityCustomApiStore.BRIDGE_PORT}", env["CLOUD_CODE_URL"])
            assertEquals("http://127.0.0.1:${AntigravityCustomApiStore.BRIDGE_PORT}/userinfo", env["USER_INFO_OVERRIDE_URL"])
            assertTrue(env["NO_PROXY"].orEmpty().contains("127.0.0.1"))
            assertTrue(env["no_proxy"].orEmpty().contains("127.0.0.1"))
            assertFalse(env.containsKey("GEMINI_API_KEY"))
            assertFalse(env.containsKey("GOOGLE_GEMINI_BASE_URL"))
            assertFalse(env.containsKey("GEMINI_BASE_URL"))

            // Real Google OAuth tokens are backed up and restored cleanly across Custom API toggle
            val realTokenFile = File(tmpHome, ".gemini/antigravity-cli/antigravity-oauth-token")
            val jetskiTokenFile = File(tmpHome, ".gemini/jetski-standalone-oauth-token")
            val unifiedTokenFile = File(tmpHome, ".gemini/antigravity-cli/antigravity-oauth-token-unified")
            val realTokenJson = """{"access_token":"ya29.real-google-user-token","expiry":"2027-01-01T00:00:00Z"}"""
            realTokenFile.writeText(realTokenJson)
            AntigravityCustomApiStore.syncAgyAuthTokens(ctx, tmpHome, bridgeToken = "unit-test-bridge-token")
            assertTrue(realTokenFile.readText().contains(AntigravityCustomApiStore.BYOK_TOKEN_PREFIX))
            assertTrue(jetskiTokenFile.readText().contains(AntigravityCustomApiStore.BYOK_TOKEN_PREFIX))
            assertTrue(unifiedTokenFile.readText().contains(AntigravityCustomApiStore.BYOK_TOKEN_PREFIX))

            // Disabling restores real Google token and deletes synthetic-only files
            AntigravityCustomApiStore.setEnabled(ctx, false)
            AntigravityCustomApiStore.syncAgySettingsFile(ctx, tmpHome)
            AntigravityCustomApiStore.syncAgyAuthTokens(ctx, tmpHome)
            val disabledJson = JSONObject(settingsFile.readText())
            assertFalse(disabledJson.has("modelProvider"))
            assertEquals("dark", disabledJson.getString("theme"))
            assertEquals(realTokenJson, realTokenFile.readText())
            assertFalse(jetskiTokenFile.exists())
            assertFalse(unifiedTokenFile.exists())
        } finally {
            tmpHome.deleteRecursively()
        }
    }

    @Test
    fun logRedactor_scrubsCustomApiKeysAndHeaders() {
        val sample = "Authorization: Bearer sk-or-v1-1234567890abcdefghij\nx-api-key: sk-ant-1234567890abcdefghij\nGEMINI_API_KEY=AIzaSyAbCdEfGhIjKlMnOpQrStUvWxYz1234\ngsk_1234567890abcdefghijklmnop"
        val clean = AntigravityLogRedactor.redact(sample)
        assertFalse(clean.contains("sk-or-v1-"))
        assertFalse(clean.contains("sk-ant-"))
        assertFalse(clean.contains("AIzaSy"))
        assertFalse(clean.contains("gsk_12345"))
    }

    @Test
    fun liveLoopbackBridge_streamsOpenAiSseThinkingTextAndToolCallToGeminiSse() {
        // Spin up a real mock OpenAI SSE server on an ephemeral loopback port
        val mockUpstream = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val upstreamPort = mockUpstream.localPort
        var receivedAuth = ""
        var receivedModel = ""
        val upstreamThread = Thread {
            try {
                mockUpstream.accept().use { sock ->
                    val reader = sock.getInputStream().bufferedReader(Charsets.UTF_8)
                    val reqLine = reader.readLine() ?: return@use
                    var contentLen = 0
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("Authorization:", ignoreCase = true)) {
                            receivedAuth = line.substringAfter(':').trim()
                        } else if (line.startsWith("Content-Length:", ignoreCase = true)) {
                            contentLen = line.substringAfter(':').trim().toIntOrNull() ?: 0
                        }
                    }
                    val buf = CharArray(contentLen)
                    var read = 0
                    while (read < contentLen) {
                        val n = reader.read(buf, read, contentLen - read)
                        if (n <= 0) break
                        read += n
                    }
                    val reqJson = JSONObject(String(buf, 0, read))
                    receivedModel = reqJson.optString("model")

                    val ssePayload = buildString {
                        append("data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"Planning...\"},\"finish_reason\":null}]}\n\n")
                        append("data: {\"choices\":[{\"delta\":{\"content\":\"Hello from 9Router!\"},\"finish_reason\":null}]}\n\n")
                        append("data: {\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"call_abc\",\"type\":\"function\",\"function\":{\"name\":\"run_cmd\",\"arguments\":\"{\\\"cmd\\\":\\\"ls\\\"}\"}}]},\"finish_reason\":null}]}\n\n")
                        append("data: {\"choices\":[{\"delta\":{},\"finish_reason\":\"tool_calls\"}],\"usage\":{\"prompt_tokens\":10,\"completion_tokens\":8,\"total_tokens\":18}}\n\n")
                        append("data: [DONE]\n\n")
                    }.toByteArray(Charsets.UTF_8)

                    val out = sock.getOutputStream()
                    val hdr = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nContent-Length: ${ssePayload.size}\r\nConnection: close\r\n\r\n"
                    out.write(hdr.toByteArray(Charsets.US_ASCII))
                    out.write(ssePayload)
                    out.flush()
                }
            } catch (_: Exception) {
            }
        }.apply { isDaemon = true; start() }

        val profile = CustomApiProfile(
            id = "test-1",
            name = "9Router Mock",
            apiType = CustomApiType.OPENAI_COMPATIBLE,
            baseUrl = "http://127.0.0.1:$upstreamPort/v1",
            apiKey = "sk-local-test-key",
            modelId = "opencode/big-pickle"
        )
        val bridge = CustomApiBridgeServer(
            context = null,
            port = 0,
            profileProvider = { profile },
            tokenProvider = { "local-bridge-token" }
        )
        bridge.start()
        try {
            var waited = 0
            while (!bridge.isListening() && waited < 2000) {
                Thread.sleep(20)
                waited += 20
            }
            assertTrue("Bridge should be listening", bridge.isListening())
            val bridgePort = bridge.getBoundPort()

            // Verify unauthorized request is rejected
            val badConn = (URL("http://127.0.0.1:$bridgePort/v1beta/models/gemini-2.5-pro:streamGenerateContent?alt=sse").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", "wrong-token")
            }
            badConn.outputStream.use { it.write("""{"contents":[{"role":"user","parts":[{"text":"hi"}]}]}""".toByteArray()) }
            assertEquals(401, badConn.responseCode)
            badConn.disconnect()

            // Authorized Gemini streaming request -> OpenAI mock -> Gemini SSE chunks
            val conn = (URL("http://127.0.0.1:$bridgePort/v1beta/models/gemini-2.5-pro:streamGenerateContent?alt=sse").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("x-goog-api-key", "local-bridge-token")
            }
            conn.outputStream.use {
                it.write("""{"contents":[{"role":"user","parts":[{"text":"Say hello"}]}]}""".toByteArray(Charsets.UTF_8))
            }
            assertEquals(200, conn.responseCode)
            val sseText = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()

            upstreamThread.join(2000)
            assertEquals("Bearer sk-local-test-key", receivedAuth)
            assertEquals("opencode/big-pickle", receivedModel)

            val dataLines = sseText.lines().filter { it.startsWith("data:") }.map { it.removePrefix("data:").trim() }
            assertTrue("Expected multiple Gemini SSE events, got: $sseText", dataLines.size >= 3)
            assertTrue(sseText.contains("\"thought\":true"))
            assertTrue(sseText.contains("Planning..."))
            assertTrue(sseText.contains("Hello from 9Router!"))
            assertTrue(sseText.contains("\"functionCall\""))
            assertTrue(sseText.contains("run_cmd"))
        } finally {
            bridge.stop()
            runCatching { mockUpstream.close() }
        }
    }

    @Test
    fun presetsUseModernModelsAndCompactToolFilterTrimsMassiveToolLists() {
        for (p in AntigravityCustomApiStore.PRESETS) {
            assertFalse("Obsolete model in preset ${p.id}: ${p.defaultModel}", p.defaultModel.contains("gpt-4.1"))
            assertFalse("Obsolete model in preset ${p.id}: ${p.defaultModel}", p.defaultModel.contains("claude-opus-4"))
            assertFalse("Obsolete model in preset ${p.id}: ${p.defaultModel}", p.defaultModel.contains("claude-sonnet-4"))
            assertFalse("Obsolete model in preset ${p.id}: ${p.defaultModel}", p.defaultModel.contains("grok-3"))
            assertFalse("Obsolete model in preset ${p.id}: ${p.defaultModel}", p.defaultModel.contains("qwen2.5"))
        }
        val decls = JSONArray()
        for (i in 1..40) {
            decls.put(JSONObject().put("name", "extra_tool_$i").put("description", "desc"))
        }
        decls.put(JSONObject().put("name", "run_command").put("description", "shell"))
        decls.put(JSONObject().put("name", "view_file").put("description", "read"))
        val tools = JSONArray().put(JSONObject().put("functionDeclarations", decls))
        val converted = CustomApiBridgeServer.convertGeminiToolsToOpenAi(tools)
        assertEquals(2, converted.length())

        assertEquals("openai", CustomApiDialog.resolveModelBrand("openai/gpt-oss-120b").key)
        assertEquals("openai", CustomApiDialog.resolveModelBrand("gpt-6.3-astra").key)
        assertEquals("anthropic", CustomApiDialog.resolveModelBrand("anthropic/claude-opus-5-6").key)
        assertEquals("gemini", CustomApiDialog.resolveModelBrand("gemini-4-hydrogen").key)
        assertEquals("qwen", CustomApiDialog.resolveModelBrand("qwen/qwen3.8-27b").key)
        assertEquals("meta", CustomApiDialog.resolveModelBrand("meta-llama/llama-4-maverick").key)
        assertEquals("deepseek", CustomApiDialog.resolveModelBrand("deepseek-reasoner").key)
        assertEquals("xai", CustomApiDialog.resolveModelBrand("grok-4").key)
        assertEquals("mistral", CustomApiDialog.resolveModelBrand("mistral-large").key)
        assertEquals("groq", CustomApiDialog.resolveModelBrand("allam-2-7b").key)

        // Proto3 int64 schema constraints ("minLength":"1", "maxItems":"3", "minItems":"2") must become JSON integers
        val protoSendMsgSchema = JSONObject("""
            {
              "type": "OBJECT",
              "properties": {
                "Message": { "type": "STRING", "minLength": "1", "nullable": false },
                "ImagePaths": { "type": "ARRAY", "maxItems": "3", "minItems": "1" }
              },
              "required": ["Message", "NonExistentField"]
            }
        """.trimIndent())
        val normalized = CustomApiBridgeServer.normalizeJsonSchema(protoSendMsgSchema)
        val msgProp = normalized.getJSONObject("properties").getJSONObject("Message")
        assertTrue("minLength must be numeric, not String", msgProp.get("minLength") is Number)
        assertEquals(1L, msgProp.getLong("minLength"))
        assertFalse("nullable must be stripped", msgProp.has("nullable"))
        val arrProp = normalized.getJSONObject("properties").getJSONObject("ImagePaths")
        assertEquals(3L, arrProp.getLong("maxItems"))
        assertEquals(1L, arrProp.getLong("minItems"))
        assertTrue("array without items must get default items", arrProp.has("items"))
        assertEquals(1, normalized.getJSONArray("required").length())
        assertEquals("Message", normalized.getJSONArray("required").getString(0))

        // agentModelSorts must use "Recommended" so Antigravity Hub's native model picker lists all models
        val modelsPayload = CustomApiBridgeServer(context = null).buildFetchAvailableModelsPayload(
            CustomApiProfile("p1", "Groq", CustomApiType.OPENAI_COMPATIBLE, "https://api.groq.com/openai/v1", "", "openai/gpt-oss-120b")
        )
        assertEquals(
            "Recommended",
            modelsPayload.getJSONArray("agentModelSorts").getJSONObject(0).getString("displayName")
        )

        // Gemini Native sanitizer strips Cloud Code internal keys (sessionId, labels, systemInstruction.role)
        // and invalid thinkingConfig (includeThoughts=true + thinkingBudget=0 / -lite models)
        val cloudCodeReq = """
            {
              "contents": [{"role":"user","parts":[{"text":"hi"}]}],
              "systemInstruction": {"role":"user","parts":[{"text":"sys"}]},
              "labels": {"cascade_id":"abc"},
              "sessionId": "12345",
              "generationConfig": {
                "maxOutputTokens": 8192,
                "thinkingConfig": {"includeThoughts": true, "thinkingBudget": 0}
              }
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val gemProfile = CustomApiProfile("g1", "Gemini", CustomApiType.GEMINI_NATIVE, "https://generativelanguage.googleapis.com", "k", "gemini-3.5-flash-lite")
        val cleanGem = JSONObject(String(CustomApiBridgeServer.sanitizeGeminiNativeRequest(cloudCodeReq, gemProfile, "gemini-3.5-flash-lite"), Charsets.UTF_8))
        assertFalse(cleanGem.has("sessionId"))
        assertFalse(cleanGem.has("labels"))
        assertFalse(cleanGem.getJSONObject("systemInstruction").has("role"))
        assertFalse(cleanGem.getJSONObject("generationConfig").has("thinkingConfig"))

        // Non-chat image/music/embedding models are filtered out of the chat model picker
        val bridgeFilter = CustomApiBridgeServer(context = null)
        assertFalse(bridgeFilter.isChatCapableModelId("gemini-3.1-flash-lite-image"))
        assertFalse(bridgeFilter.isChatCapableModelId("lyria-4"))
        assertFalse(bridgeFilter.isChatCapableModelId("gpt-image-2.6"))
        assertFalse(bridgeFilter.isChatCapableModelId("gemini-embedding-2"))
        assertTrue(bridgeFilter.isChatCapableModelId("gemini-3.5-flash-lite"))
        assertTrue(bridgeFilter.isChatCapableModelId("gemini-4-hydrogen"))
        assertTrue(bridgeFilter.isChatCapableModelId("openai/gpt-oss-120b"))
        assertTrue(bridgeFilter.isChatCapableModelId("claude-opus-5-6"))
    }

    @Test
    fun v1InternalCloudCodeEndpoints_serveUserinfoModelsAndWrappedSseStream() {
        val mockUpstream = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val upstreamPort = mockUpstream.localPort
        val upstreamThread = Thread {
            try {
                mockUpstream.accept().use { sock ->
                    val reader = sock.getInputStream().bufferedReader(Charsets.UTF_8)
                    reader.readLine()
                    var contentLen = 0
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                        if (line.startsWith("Content-Length:", ignoreCase = true)) {
                            contentLen = line.substringAfter(':').trim().toIntOrNull() ?: 0
                        }
                    }
                    val buf = CharArray(contentLen)
                    var read = 0
                    while (read < contentLen) {
                        val n = reader.read(buf, read, contentLen - read)
                        if (n <= 0) break
                        read += n
                    }
                    val payload = (
                        "data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"Checking Groq...\"},\"finish_reason\":null}]}\n\n" +
                        "data: {\"choices\":[{\"delta\":{\"content\":\"Real Hub on Groq!\"},\"finish_reason\":\"stop\"}]}\n\n" +
                        "data: [DONE]\n\n"
                    ).toByteArray(Charsets.UTF_8)
                    val out = sock.getOutputStream()
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nContent-Length: ${payload.size}\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII))
                    out.write(payload)
                    out.flush()
                }
            } catch (_: Exception) {}
        }.apply { isDaemon = true; start() }

        val profile = CustomApiProfile(
            id = "groq-1",
            name = "Groq",
            apiType = CustomApiType.OPENAI_COMPATIBLE,
            baseUrl = "http://127.0.0.1:$upstreamPort/v1",
            apiKey = "gsk_test1234567890",
            modelId = "openai/gpt-oss-120b"
        )
        val bridge = CustomApiBridgeServer(
            context = null,
            port = 0,
            profileProvider = { profile },
            tokenProvider = { "hub-tok" }
        )
        bridge.start()
        try {
            var waited = 0
            while (!bridge.isListening() && waited < 2000) { Thread.sleep(20); waited += 20 }
            val p = bridge.getBoundPort()
            val bearer = "Bearer ${AntigravityCustomApiStore.BYOK_TOKEN_PREFIX}hub-tok"

            // 1. /userinfo
            val uiConn = (URL("http://127.0.0.1:$p/userinfo").openConnection() as HttpURLConnection).apply {
                setRequestProperty("Authorization", bearer)
            }
            assertEquals(200, uiConn.responseCode)
            val uiJson = JSONObject(uiConn.inputStream.bufferedReader().use { it.readText() })
            assertEquals("groq@custom.api", uiJson.getString("email"))
            uiConn.disconnect()

            // 2. /v1internal:loadCodeAssist
            val lcaConn = (URL("http://127.0.0.1:$p/v1internal:loadCodeAssist").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Authorization", bearer)
            }
            lcaConn.outputStream.use { it.write("{}".toByteArray()) }
            assertEquals(200, lcaConn.responseCode)
            val lcaJson = JSONObject(lcaConn.inputStream.bufferedReader().use { it.readText() })
            assertEquals("local-byok-project", lcaJson.getString("cloudaicompanionProject"))
            lcaConn.disconnect()

            // 3. /v1internal:fetchAvailableModels
            val famConn = (URL("http://127.0.0.1:$p/v1internal:fetchAvailableModels").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Authorization", bearer)
            }
            famConn.outputStream.use { it.write("{}".toByteArray()) }
            assertEquals(200, famConn.responseCode)
            val famJson = JSONObject(famConn.inputStream.bufferedReader().use { it.readText() })
            assertEquals("openai/gpt-oss-120b", famJson.getString("defaultAgentModelId"))
            assertTrue(famJson.getJSONObject("models").has("openai/gpt-oss-120b"))
            famConn.disconnect()

            // 4. /v1internal:streamGenerateContent?alt=sse (wrapped {"response": ...})
            val streamConn = (URL("http://127.0.0.1:$p/v1internal:streamGenerateContent?alt=sse").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", bearer)
            }
            streamConn.outputStream.use {
                it.write("""{"project":"local-byok-project","model":"openai/gpt-oss-120b","request":{"contents":[{"role":"user","parts":[{"text":"hi"}]}]}}""".toByteArray(Charsets.UTF_8))
            }
            assertEquals(200, streamConn.responseCode)
            val sse = streamConn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            streamConn.disconnect()
            upstreamThread.join(2000)
            assertTrue(sse.contains("\"response\":{"))
            assertTrue(sse.contains("Checking Groq..."))
            assertTrue(sse.contains("Real Hub on Groq!"))
        } finally {
            bridge.stop()
            runCatching { mockUpstream.close() }
        }
    }

    @Test
    fun realAgyHub_bootsZeroGoogleAccountAgainstCompiledCustomApiBridgeServer() {
        val agyBin = File("/usr/local/bin/agy")
        if (!agyBin.isFile || !agyBin.canExecute()) return

        val profile = CustomApiProfile(
            id = "e2e-groq",
            name = "Groq",
            apiType = CustomApiType.OPENAI_COMPATIBLE,
            baseUrl = "https://api.groq.com/openai/v1",
            apiKey = "gsk_test_dummy",
            modelId = "openai/gpt-oss-120b"
        )
        val bridgeTok = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val bridge = CustomApiBridgeServer(
            context = null,
            port = 0,
            profileProvider = { profile },
            tokenProvider = { bridgeTok }
        )
        bridge.start()
        val tmpHome = File.createTempFile("agy_e2e_hub_", "").apply {
            delete()
            mkdirs()
        }
        var proc: Process? = null
        try {
            var waited = 0
            while (!bridge.isListening() && waited < 2000) {
                Thread.sleep(20)
                waited += 20
            }
            assertTrue("Compiled CustomApiBridgeServer must listen", bridge.isListening())
            val bridgePort = bridge.getBoundPort()

            val tokJson = JSONObject()
                .put("access_token", "${AntigravityCustomApiStore.BYOK_TOKEN_PREFIX}$bridgeTok")
                .put("token_type", "Bearer")
                .put("refresh_token", "1//agy-byok-local")
                .put("expiry", "2099-12-31T23:59:59Z")
                .toString()
            listOf(
                File(tmpHome, ".gemini/antigravity-cli/antigravity-oauth-token"),
                File(tmpHome, ".gemini/antigravity-cli/antigravity-oauth-token-unified"),
                File(tmpHome, ".gemini/jetski-standalone-oauth-token"),
                File(tmpHome, ".gemini/jetski-standalone-oauth-token-unified")
            ).forEach { f ->
                f.parentFile?.mkdirs()
                f.writeText(tokJson, Charsets.UTF_8)
            }

            val freeHubPort = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { it.localPort }
            val pb = ProcessBuilder(agyBin.absolutePath, "--hub", "--hub-port=$freeHubPort")
            pb.environment()["HOME"] = tmpHome.absolutePath
            pb.environment()["AGY_ENABLE_HUB"] = "1"
            pb.environment()["AGY_CLI_DISABLE_AUTO_UPDATE"] = "1"
            pb.environment()["CLOUD_CODE_URL"] = "http://127.0.0.1:$bridgePort"
            pb.environment()["USER_INFO_OVERRIDE_URL"] = "http://127.0.0.1:$bridgePort/userinfo"
            pb.environment()["NO_PROXY"] = "localhost,127.0.0.1,::1"
            pb.environment()["no_proxy"] = "localhost,127.0.0.1,::1"
            pb.redirectErrorStream(true)
            proc = pb.start()

            val logBuf = StringBuilder()
            val logThread = Thread {
                runCatching {
                    proc.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                        synchronized(logBuf) { logBuf.append(line).append('\n') }
                    }
                }
            }.apply { isDaemon = true; start() }

            var bootTok = ""
            val tokRegex = Regex("#t=([a-zA-Z0-9_-]+)")
            val deadline = System.currentTimeMillis() + 12_000L
            while (System.currentTimeMillis() < deadline) {
                val text = synchronized(logBuf) { logBuf.toString() }
                val m = tokRegex.find(text)
                if (m != null) {
                    bootTok = m.groupValues[1]
                    break
                }
                Thread.sleep(100)
            }
            assertTrue("agy --hub should print #t= bootstrap token", bootTok.isNotEmpty())

            val origin = "http://localhost:$freeHubPort"
            fun postHubJson(path: String, jsonBody: String, extraHeaders: Map<String, String> = emptyMap()): Pair<Int, String> {
                val payload = jsonBody.toByteArray(Charsets.UTF_8)
                java.net.Socket("127.0.0.1", freeHubPort).use { sock ->
                    sock.soTimeout = 8000
                    val sb = StringBuilder()
                    sb.append("POST ").append(path).append(" HTTP/1.1\r\n")
                    sb.append("Host: localhost:").append(freeHubPort).append("\r\n")
                    sb.append("Origin: ").append(origin).append("\r\n")
                    sb.append("Content-Type: application/json\r\n")
                    sb.append("Content-Length: ").append(payload.size).append("\r\n")
                    sb.append("Connection: close\r\n")
                    for ((k, v) in extraHeaders) sb.append(k).append(": ").append(v).append("\r\n")
                    sb.append("\r\n")
                    val out = sock.getOutputStream()
                    out.write(sb.toString().toByteArray(Charsets.US_ASCII))
                    out.write(payload)
                    out.flush()
                    val raw = sock.getInputStream().readBytes().toString(Charsets.UTF_8)
                    val splitIdx = raw.indexOf("\r\n\r\n")
                    val head = if (splitIdx >= 0) raw.substring(0, splitIdx) else raw
                    val body = if (splitIdx >= 0) raw.substring(splitIdx + 4) else ""
                    val status = head.lineSequence().firstOrNull()?.split(' ')?.getOrNull(1)?.toIntOrNull() ?: -1
                    return status to body
                }
            }

            val (authCode, authBody) = postHubJson("/auth", """{"bootstrapToken":"$bootTok"}""")
            assertEquals("Hub /auth failed: $authBody", 200, authCode)
            val sessionTok = JSONObject(authBody).getString("sessionToken")

            fun callRpc(method: String): JSONObject {
                val (code, body) = postHubJson(
                    "/exa.language_server_pb.LanguageServerService/$method",
                    "{}",
                    mapOf("Connect-Protocol-Version" to "1", "x-codeium-csrf-token" to sessionTok)
                )
                assertEquals("RPC $method should return 200: $body", 200, code)
                return JSONObject(body)
            }

            Thread.sleep(1000)
            val hasTok = callRpc("HasAuthToken")
            assertTrue("HasAuthToken must be true: $hasTok", hasTok.optBoolean("hasToken", false))

            val authStatus = callRpc("GetAuthStatus")
            assertTrue(
                "GetAuthStatus.authResult.hasValidAuth must be true (not login screen!): $authStatus",
                authStatus.optJSONObject("authResult")?.optBoolean("hasValidAuth", false) == true
            )

            val userStatus = callRpc("GetUserStatus").optJSONObject("userStatus")
            assertNotNull("GetUserStatus must be populated", userStatus)
            assertEquals("groq@custom.api", userStatus?.optString("email"))
            assertEquals(
                "TEAMS_TIER_PRO",
                userStatus?.optJSONObject("planStatus")?.optJSONObject("planInfo")?.optString("teamsTier")
            )

            val modelsResp = callRpc("GetCascadeModelConfigData")
            val configs = modelsResp.optJSONArray("clientModelConfigs")
            assertNotNull("clientModelConfigs must be populated", configs)
            assertTrue("Must have at least 1 custom model", (configs?.length() ?: 0) >= 1)
            assertEquals("openai/gpt-oss-120b", configs?.getJSONObject(0)?.optString("label"))
            logThread.interrupt()
        } finally {
            proc?.destroy()
            runCatching { proc?.waitFor() }
            bridge.stop()
            tmpHome.deleteRecursively()
        }
    }
}
