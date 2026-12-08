package br.com.jarvis.hybrid

import br.com.jarvis.ai.AIError
import br.com.jarvis.ai.AIException
import com.google.gson.JsonObject

enum class ProviderProblem { Connection, Dns, Tls, Timeout, Credential, Quota, Request, Model, Region, Unavailable, OutputLimit, Blocked, Response }

sealed interface ProviderDiagnostic {
    data object Testing : ProviderDiagnostic
    data object Success : ProviderDiagnostic
    data class Failure(val problem: ProviderProblem, val httpStatus: Int? = null) : ProviderDiagnostic
}

private class ProviderFailure(val diagnostic: ProviderDiagnostic.Failure) : Exception()

internal fun providerError(problem: ProviderProblem, status: Int? = null): AIException {
    val reason = when (problem) {
        ProviderProblem.Credential -> AIError.ProviderAuthentication
        ProviderProblem.Quota -> AIError.ProviderQuota
        ProviderProblem.Timeout -> AIError.Timeout
        else -> AIError.ProviderUnavailable
    }
    return AIException(reason, ProviderFailure(ProviderDiagnostic.Failure(problem, status)))
}

internal fun AIException.diagnostic(): ProviderDiagnostic.Failure =
    (cause as? ProviderFailure)?.diagnostic ?: ProviderDiagnostic.Failure(when (reason) {
        AIError.ProviderAuthentication -> ProviderProblem.Credential
        AIError.ProviderQuota -> ProviderProblem.Quota
        AIError.Timeout -> ProviderProblem.Timeout
        else -> ProviderProblem.Response
    })

internal fun httpFailure(code: Int, error: JsonObject?): AIException {
    val status = error?.get("status")?.takeIf { it.isJsonPrimitive }?.asString
    val details = error?.get("details")?.takeIf { it.isJsonArray }?.asJsonArray?.toList().orEmpty()
    val invalidKey = details.any {
        it.isJsonObject && it.asJsonObject.get("reason")?.takeIf { value -> value.isJsonPrimitive }
            ?.asString in setOf("API_KEY_INVALID", "API_KEY_SERVICE_BLOCKED", "API_KEY_HTTP_REFERRER_BLOCKED",
                "API_KEY_ANDROID_APP_BLOCKED", "API_KEY_IP_ADDRESS_BLOCKED", "API_KEY_EXPIRED")
    }
    val problem = when {
        code == 401 || code == 403 || invalidKey || status == "UNAUTHENTICATED" -> ProviderProblem.Credential
        code == 402 || code == 429 -> ProviderProblem.Quota
        code == 404 -> ProviderProblem.Model
        code == 408 || code == 504 -> ProviderProblem.Timeout
        code == 400 && status == "FAILED_PRECONDITION" -> ProviderProblem.Region
        code == 400 || code == 422 -> ProviderProblem.Request
        else -> ProviderProblem.Unavailable
    }
    return providerError(problem, code)
}
