package br.com.jarvis.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import br.com.jarvis.HomeState
import br.com.jarvis.ChatState
import br.com.jarvis.ChatViewModel
import br.com.jarvis.R

internal enum class Destination(val label: Int, val description: Int) {
    Home(R.string.nav_home, R.string.home_description),
    Chat(R.string.nav_chat, R.string.chat_description),
    Skills(R.string.nav_skills, R.string.skills_description),
    Devices(R.string.nav_devices, R.string.devices_description),
    Memories(R.string.nav_memories, R.string.memories_description),
    Settings(R.string.nav_settings, R.string.settings_description),
    Diagnostics(R.string.nav_diagnostics, R.string.diagnostics_description),
    More(R.string.nav_more, R.string.more_description),
}

private val compactTabs = listOf(Destination.Home, Destination.Chat, Destination.Skills, Destination.More)
private val secondaryDestinations = listOf(Destination.Devices, Destination.Memories, Destination.Settings, Destination.Diagnostics)

@Composable
internal fun JarvisApp(
    homeState: HomeState,
    onAcknowledge: () -> Unit,
    onRetry: () -> Unit,
    chatState: ChatState,
    chat: ChatViewModel,
    onStartVoice: () -> Unit,
    memories: @Composable () -> Unit,
    devices: @Composable () -> Unit,
    internet: @Composable () -> Unit,
    updates: @Composable () -> Unit,
) {
    var destination by rememberSaveable { mutableStateOf(Destination.Home) }
    var animate by rememberSaveable { mutableStateOf(true) }
    var preview by rememberSaveable { mutableStateOf(CoreState.Idle) }

    BoxWithConstraints {
        val expanded = maxWidth >= 840.dp
        BackHandler(destination != Destination.Home) {
            destination = if (!expanded && destination in secondaryDestinations) Destination.More else Destination.Home
        }
        val activeTab = if (destination in secondaryDestinations) Destination.More else destination
        Scaffold(
            containerColor = Abyss,
            bottomBar = {
                if (!expanded) {
                    Surface(color = Navy) {
                        Column {
                            HorizontalDivider(color = Frame)
                            Row(
                                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 6.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                compactTabs.forEach { tab ->
                                    DestinationButton(tab, tab == activeTab, { destination = tab }, Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            },
        ) { insets ->
            Row(
                Modifier.fillMaxSize().padding(insets).background(
                    Brush.verticalGradient(listOf(Navy, Abyss, Abyss)),
                ),
            ) {
                if (expanded) {
                    Surface(color = Abyss) {
                        Column(
                            Modifier.width(216.dp).verticalScroll(rememberScrollState()).padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Wordmark()
                            Destination.entries.filter { it != Destination.More }.forEach { item ->
                                DestinationButton(item, item == destination, { destination = item }, Modifier.fillMaxWidth())
                            }
                        }
                    }
                }

                val page: @Composable (Destination) -> Unit = { current ->
                    Column(
                        modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth()
                            .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        if (!expanded) Wordmark()
                        if (current != Destination.Home) {
                            ScreenHeading(current.label, current.description)
                        }
                        when (current) {
                            Destination.Home -> HomeScreen(
                                homeState, animate, onAcknowledge, onRetry, chatState, onStartVoice, chat::stopVoice,
                                chat::allowSystemRecognition,
                            )
                            Destination.Chat -> LocalChatScreen(chatState, chat, onStartVoice)
                            Destination.Skills -> {
                                NativeSkills(chatState, chat::testTool, chat::stopVoice)
                                SkillsScreen()
                            }
                            Destination.Devices -> devices()
                            Destination.Memories -> {
                                MemoriesScreen(homeState, onRetry)
                                memories()
                            }
                            Destination.Settings -> {
                                SettingsScreen(animate, onAnimate = { animate = it })
                                VoiceSettings(chatState, chat)
                                internet()
                                updates()
                            }
                            Destination.Diagnostics -> DiagnosticsScreen(homeState, preview, animate, onPreview = { preview = it })
                            Destination.More -> MoreScreen(onOpen = { destination = it })
                        }
                    }
                }

                Box(Modifier.weight(1f).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    if (animate) {
                        AnimatedContent(
                            targetState = destination,
                            transitionSpec = { fadeIn() togetherWith fadeOut() },
                            label = "destination",
                        ) { current -> page(current) }
                    } else {
                        key(destination) { page(destination) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DestinationButton(
    destination: Destination,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextButton(
        onClick = onClick,
        modifier = modifier.semantics {
            selected = active
            role = Role.Tab
        },
    ) {
        Text(
            stringResource(destination.label),
            color = if (active) Cyan else Steel,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun StateChip(state: CoreState, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(stringResource(state.label)) })
}

@Composable
private fun Wordmark() {
    Text(stringResource(R.string.app_name), color = Cyan, style = MaterialTheme.typography.titleLarge)
}

@Composable
private fun ScreenHeading(title: Int, description: Int) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(description), color = Steel, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun MoreScreen(onOpen: (Destination) -> Unit) {
    secondaryDestinations.forEach { item ->
        JarvisPanel(onClick = { onOpen(item) }) {
            Text(stringResource(item.label), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(item.description), color = Steel)
        }
    }
}
