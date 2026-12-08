package br.com.jarvis.tool

import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.withTimeoutOrNull

class AppLaunchAnnouncement(val speak: suspend (String) -> Unit) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<AppLaunchAnnouncement>
}

internal suspend fun announceAppLaunch(text: String) {
    val announcement = coroutineContext[AppLaunchAnnouncement] ?: return
    withTimeoutOrNull(3_500) { announcement.speak(text) }
}
