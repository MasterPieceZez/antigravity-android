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
@Config(sdk = [33])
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
            settingsFile.writeText("""{"theme":"dark","customFlag":true}""")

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

            val enabledJson = JSONObject(settingsFile.readText())
            assertEquals("gemini", enabledJson.getString("modelProvider"))
            assertEquals("dark", enabledJson.getString("theme"))
            assertTrue(enabledJson.getBoolean("customFlag"))

            val env = LinkedHashMap<String, String>()
            AntigravityCustomApiStore.applyHubEnvOverrides(ctx, env)
            assertEquals("http://127.0.0.1:${AntigravityCustomApiStore.BRIDGE_PORT}", env["CLOUD_CODE_URL"])
            assertEquals("http://127.0.0.1:${AntigravityCustomApiStore.BRIDGE_PORT}/userinfo", env["USER_INFO_OVERRIDE_URL"])
            assertEquals("http://127.0.0.1:${AntigravityCustomApiStore.BRIDGE_PORT}", env["GOOGLE_GEMINI_BASE_URL"])
            assertEquals("http://127.0.0.1:${AntigravityCustomApiStore.BRIDGE_PORT}", env["GEMINI_BASE_URL"])
            assertNotNull(env["GEMINI_API_KEY"])

            // Real Google OAuth token is backed up and restored cleanly across Custom API toggle
            val realTokenFile = File(tmpHome, ".gemini/antigravity-cli/antigravity-oauth-token")
            val realTokenJson = """{"access_token":"ya29.real-google-user-token","expiry":"2027-01-01T00:00:00Z"}"""
            realTokenFile.writeText(realTokenJson)
            AntigravityCustomApiStore.syncAgyAuthTokens(ctx, tmpHome)
            assertTrue(realTokenFile.readText().contains(AntigravityCustomApiStore.BYOK_TOKEN_PREFIX))

            // Disabling removes modelProvider without clobbering other settings and restores real Google token
            AntigravityCustomApiStore.setEnabled(ctx, false)
            AntigravityCustomApiStore.syncAgySettingsFile(ctx, tmpHome)
            AntigravityCustomApiStore.syncAgyAuthTokens(ctx, tmpHome)
            val disabledJson = JSONObject(settingsFile.readText())
            assertFalse(disabledJson.has("modelProvider"))
            assertEquals("dark", disabledJson.getString("theme"))
            assertEquals(realTokenJson, realTokenFile.readText())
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
        assertEquals("openai", CustomApiDialog.resolveModelBrand("gpt-5.4").key)
        assertEquals("anthropic", CustomApiDialog.resolveModelBrand("anthropic/claude-sonnet-4.6").key)
        assertEquals("gemini", CustomApiDialog.resolveModelBrand("gemini-2.5-pro").key)
        assertEquals("qwen", CustomApiDialog.resolveModelBrand("qwen/qwen3.8-27b").key)
        assertEquals("meta", CustomApiDialog.resolveModelBrand("meta-llama/llama-4-maverick").key)
        assertEquals("deepseek", CustomApiDialog.resolveModelBrand("deepseek-reasoner").key)
        assertEquals("xai", CustomApiDialog.resolveModelBrand("grok-4").key)
        assertEquals("mistral", CustomApiDialog.resolveModelBrand("mistral-large").key)
        assertEquals("groq", CustomApiDialog.resolveModelBrand("allam-2-7b").key)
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
}
