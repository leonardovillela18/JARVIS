package br.com.jarvis.hybrid

import br.com.jarvis.ai.AIFunction
import br.com.jarvis.ai.AIProvider
import br.com.jarvis.ai.ChatRequest
import br.com.jarvis.ai.FunctionRound
import br.com.jarvis.ai.ToolExchange
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudProviderProtocolTest {
    @Test fun geminiOmitsSchemasForNoArgumentToolsAndKeepsSchemasForParameterizedTools() {
        val body = GeminiAIProvider.payload(ChatRequest("local", "Teste", provider = AIProvider.Gemini,
            functions = listOf(AIFunction("bateria", "Consulta sem argumento", emptyMap()),
                AIFunction("clima", "Consulta por cidade", mapOf("cidade" to br.com.jarvis.ai.FunctionParameter("string", "Cidade"))))))
        val declarations = body.getAsJsonArray("tools")[0].asJsonObject.getAsJsonArray("functionDeclarations")
        assertFalse(declarations[0].asJsonObject.has("parametersJsonSchema"))
        assertTrue(declarations[1].asJsonObject.has("parametersJsonSchema"))
        assertEquals("MINIMAL", body.getAsJsonObject("generationConfig").getAsJsonObject("thinkingConfig").get("thinkingLevel").asString)
    }

    @Test fun reportsCredentialRejectionEvenWhenGoogleUsesHttp400() {
        val response = json("""{"status":"INVALID_ARGUMENT","message":"private server text","details":[{"reason":"API_KEY_INVALID"}]}""")
        val diagnosis = httpFailure(400, response).diagnostic()
        assertEquals(ProviderProblem.Credential, diagnosis.problem)
        assertEquals(400, diagnosis.httpStatus)
        assertFalse(diagnosis.toString().contains("private server text"))
        assertEquals(ProviderProblem.Request, httpFailure(400, null).diagnostic().problem)
        assertEquals(ProviderProblem.Model, httpFailure(404, null).diagnostic().problem)
        assertEquals(ProviderProblem.Quota, httpFailure(429, null).diagnostic().problem)
    }

    @Test fun geminiResendsOrderedSignedPartsAndResultsWithOriginalIds() {
        val modelReply = """{"role":"model","parts":[
            {"functionCall":{"name":"primeira","id":"fc1","args":{}},"thoughtSignature":"opaque"},
            {"functionCall":{"name":"segunda","id":"fc2","args":{}}}
        ]}"""
        val reply = GeminiAIProvider.decode(json("""{"candidates":[{"content":$modelReply}]}"""))
        val request = ChatRequest("local", "Compare", provider = AIProvider.Gemini,
            functions = listOf(AIFunction("primeira", "descrição", emptyMap())),
            functionRounds = listOf(FunctionRound(requireNotNull(reply.nativeReply),
                listOf("""{"status":"Success","value":37}""", """{"status":"PermissionDenied"}"""))),
            allowFunctions = false)
        val payload = GeminiAIProvider.payload(request)
        val contents = payload.getAsJsonArray("contents")
        assertEquals(json(modelReply), contents[1].asJsonObject)
        val responseParts = contents[2].asJsonObject.getAsJsonArray("parts")
        assertEquals("fc1", responseParts[0].asJsonObject.getAsJsonObject("functionResponse").get("id").asString)
        assertEquals("fc2", responseParts[1].asJsonObject.getAsJsonObject("functionResponse").get("id").asString)
        assertTrue(responseParts.toString().contains("PermissionDenied"))
        assertTrue(payload.get("toolConfig").toString().contains("NONE"))
    }

    @Test fun geminiHidesThoughtTextFromUserAndReadsReportedUsage() {
        val response = json("""{"candidates":[{"content":{"parts":[{"thought":true,"text":"internal"},{"text":"Olá, senhor."}]}}],
            "usageMetadata":{"promptTokenCount":41,"candidatesTokenCount":3,"thoughtsTokenCount":8}}""")
        assertEquals("Olá, senhor.", GeminiAIProvider.decode(response).text)
        assertEquals(41L, GeminiAIProvider.usage(response).inputTokens)
        assertEquals(11L, GeminiAIProvider.usage(response).outputTokens)
    }

    @Test fun openAiMatchesTheToolMessageToTheCallAndDisablesStorage() {
        val native = """{"type":"function","id":"call_1","function":{"name":"cotacao","arguments":"{}"}}"""
        val reply = OpenAIProvider.decode(json("""{"choices":[{"message":{"tool_calls":[$native]}}]}"""))
        val body = OpenAIProvider.payload(ChatRequest("local", "Cotação", provider = AIProvider.OpenAI,
            functions = listOf(AIFunction("cotacao", "Cotação", emptyMap())),
            toolExchange = ToolExchange(reply.text, """{"status":"Success"}""", reply.nativeReply)))
        assertFalse(body.get("store").asBoolean)
        assertEquals("none", body.get("tool_choice").asString)
        val messages = body.getAsJsonArray("messages")
        assertEquals("call_1", messages[3].asJsonObject.get("tool_call_id").asString)
    }

    private fun json(value: String) = JsonParser.parseString(value).asJsonObject
}
