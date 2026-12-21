package br.com.jarvis.vision

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull

internal class PhotoApproval {
    private val approved = CompletableDeferred<Unit>()
    private val used = AtomicBoolean()

    fun approve() = approved.complete(Unit)

    suspend fun once(send: suspend () -> VisualReply): VisualReply? {
        withTimeoutOrNull(60_000) { approved.await() } ?: return null
        currentCoroutineContext().ensureActive()
        if (!used.compareAndSet(false, true)) return null
        return send()
    }
}
