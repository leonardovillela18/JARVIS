package br.com.jarvis

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

class YouTubeAccessibilityService : AccessibilityService() {
    private val voice get() = (application as JarvisApplication).assistantVoice

    override fun onServiceConnected() {
        voice.youtubeControls = this
    }

    override fun onDestroy() {
        if (voice.youtubeControls === this) voice.youtubeControls = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    internal fun isYouTubeVisible(): Boolean = youtubeRoot() != null

    internal suspend fun execute(command: YouTubeCommand) {
        val completed = when (command) {
            YouTubeCommand.Next -> scroll(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            YouTubeCommand.Previous -> scroll(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
            YouTubeCommand.Play -> playInFullscreen()
            YouTubeCommand.Exit -> leavePlayer()
            YouTubeCommand.Stop -> true
        }
        if (!completed && isYouTubeVisible()) {
            Toast.makeText(this, if (command == YouTubeCommand.Play) R.string.youtube_play_unavailable
                else R.string.youtube_action_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun youtubeRoot(): AccessibilityNodeInfo? =
        rootInActiveWindow?.takeIf { it.packageName?.toString() == YOUTUBE_PACKAGE }

    private fun scroll(action: Int): Boolean {
        val nodes = visibleNodes()
        if (isWatchScreen(nodes)) return false
        return nodes.filter { node -> node.isScrollable && node.actionList.any { it.id == action } }
            .sortedByDescending { node -> node.bounds().let { it.width().toLong() * it.height() } }
            .any { list -> scrollOneRow(list, action) || list.performAction(action) }
    }

    private fun scrollOneRow(list: AccessibilityNodeInfo, action: Int): Boolean {
        val scrollToPosition = AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_TO_POSITION.id
        if (list.actionList.none { it.id == scrollToPosition }) return false
        val firstRow = (0 until list.childCount).asSequence()
            .mapNotNull(list::getChild)
            .filter { it.isVisibleToUser && it.bounds().intersect(list.bounds()) }
            .mapNotNull { it.collectionItemInfo?.rowIndex }.minOrNull() ?: return false
        val destination = firstRow + if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) 1 else -1
        val rowCount = list.collectionInfo?.rowCount?.takeIf { it > 0 } ?: return false
        return destination in 0 until rowCount && list.performAction(scrollToPosition, Bundle().apply {
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_ROW_INT, destination)
            putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_COLUMN_INT, 0)
        })
    }

    private suspend fun playInFullscreen(): Boolean {
        val nodes = visibleNodes()
        if (!isWatchScreen(nodes)) {
            val video = nodes.asSequence().filter { it.id in videoCards }
                .mapNotNull { it.clickableCard() }
                .minByOrNull { it.bounds().centerY() }
                ?: return false
            if (!video.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return false
        } else {
            nodes.firstOrNull { it.hasLabel(playLabels) }?.click()
        }
        return withTimeoutOrNull(7_000) {
            var controlsRevealed = false
            while (isYouTubeVisible()) {
                val current = visibleNodes()
                if (current.any { it.hasLabel(exitFullscreenLabels) }) return@withTimeoutOrNull true
                val fullscreen = current.firstOrNull { it.hasLabel(fullscreenLabels) }
                    ?: current.firstOrNull { it.id == "fullscreen_button" && portraitWindow() }
                if (fullscreen?.click() == true) return@withTimeoutOrNull waitForFullscreen()
                if (!controlsRevealed) {
                    controlsRevealed = current.firstOrNull { it.id in playerSurfaces }?.click() == true
                }
                delay(300)
            }
            false
        } == true
    }

    private suspend fun waitForFullscreen(): Boolean {
        repeat(10) {
            val bounds = youtubeRoot()?.bounds()
            if (bounds != null && (bounds.width() > bounds.height() ||
                    visibleNodes().any { it.hasLabel(exitFullscreenLabels) })) {
                return true
            }
            delay(200)
        }
        return false
    }

    private suspend fun leavePlayer(): Boolean {
        val nodes = visibleNodes()
        if (!isWatchScreen(nodes)) return false
        val fullscreenExit = nodes.firstOrNull { it.hasLabel(exitFullscreenLabels) }
        if (fullscreenExit?.click() != true && !performGlobalAction(GLOBAL_ACTION_BACK)) return false
        delay(850)
        val current = visibleNodes()
        if (!isWatchScreen(current)) return current.isNotEmpty()
        val collapse = current.firstOrNull { it.id == "minimize_button" || it.hasLabel(minimizeLabels) }
        return collapse?.click() == true || (isYouTubeVisible() && performGlobalAction(GLOBAL_ACTION_BACK))
    }

    private fun portraitWindow(): Boolean = youtubeRoot()?.bounds()?.let { it.height() >= it.width() } == true

    private fun isWatchScreen(nodes: List<AccessibilityNodeInfo>): Boolean =
        nodes.any { it.id in watchControls || it.hasLabel(fullscreenLabels) || it.hasLabel(exitFullscreenLabels) } ||
            (nodes.none { it.id in feedLists } && nodes.any { it.id in playerSurfaces })

    private fun visibleNodes(): List<AccessibilityNodeInfo> {
        val root = youtubeRoot() ?: return emptyList()
        val remaining = ArrayDeque<AccessibilityNodeInfo>()
        remaining.add(root)
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        var inspected = 0
        while (remaining.isNotEmpty() && inspected++ < 900) {
            val node = remaining.removeFirst()
            if (node.packageName?.toString() != YOUTUBE_PACKAGE || !node.isVisibleToUser) continue
            nodes += node
            for (index in 0 until node.childCount) node.getChild(index)?.let(remaining::addLast)
        }
        return nodes
    }

    private fun AccessibilityNodeInfo.clickableCard(): AccessibilityNodeInfo? =
        generateSequence(this) { it.parent }.take(4).takeWhile {
            it.packageName?.toString() == YOUTUBE_PACKAGE && !it.isScrollable
        }.firstOrNull { it.isClickable && it.bounds().height() > 0 }

    private fun AccessibilityNodeInfo.click(): Boolean =
        isVisibleToUser && performAction(AccessibilityNodeInfo.ACTION_CLICK)

    private fun AccessibilityNodeInfo.bounds() = Rect().also(::getBoundsInScreen)

    private val AccessibilityNodeInfo.id get() = viewIdResourceName?.substringAfterLast('/')

    private fun AccessibilityNodeInfo.hasLabel(labels: Set<String>): Boolean =
        contentDescription?.toString()?.trim()?.lowercase() in labels ||
            text?.toString()?.trim()?.lowercase() in labels

    private companion object {
        val videoCards = setOf("video_with_context", "video_info", "video_info_container", "video_title", "video_thumbnail")
        val playerSurfaces = setOf("player_view", "player_view_container", "watch_player", "player_overlays")
        val watchControls = setOf("fullscreen_button", "minimize_button", "watch_player", "watch_while_player")
        val feedLists = setOf("results", "recycler_view", "browse_results", "contents")
        val playLabels = setOf("play", "reproduzir")
        val fullscreenLabels = setOf("full screen", "enter full screen", "tela cheia", "entrar em tela cheia")
        val exitFullscreenLabels = setOf("exit full screen", "sair da tela cheia", "sair do modo tela cheia")
        val minimizeLabels = setOf("minimize", "minimizar", "minimizar vídeo", "minimizar player")
    }
}
