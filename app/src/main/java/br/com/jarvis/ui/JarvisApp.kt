package br.com.jarvis.ui

import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.LaunchedEffect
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

internal enum class Destination(val label: Int) {
    Home(R.string.nav_home),
    Chat(R.string.nav_chat),
    Skills(R.string.nav_skills),
    Devices(R.string.nav_devices),
    Computers(R.string.nav_computers),
    Memories(R.string.nav_memories),
    Intelligence(R.string.intel_title),
    Integrations(R.string.pa_title),
    Organization(R.string.org_name),
    Settings(R.string.nav_settings),
    VoiceLab(R.string.lab_title),
    Diagnostics(R.string.nav_diagnostics),
    More(R.string.nav_more),
}

private val compactTabs = listOf(Destination.Home, Destination.Chat, Destination.Skills, Destination.More)
private val secondaryDestinations = listOf(Destination.VoiceLab, Destination.Intelligence, Destination.Integrations, Destination.Organization, Destination.Computers, Destination.Devices, Destination.Memories, Destination.Settings, Destination.Diagnostics)

@Composable
internal fun JarvisApp(
    vision: br.com.jarvis.vision.VisionEngine,
    homeState: HomeState,
    onAcknowledge: () -> Unit,
    onRetry: () -> Unit,
    chatState: ChatState,
    chat: ChatViewModel,
    onStartVoice: () -> Unit,
    accent: JarvisAccent,
    appearanceError: Boolean,
    onAccent: (JarvisAccent) -> Unit,
    memories: @Composable () -> Unit,
    devices: @Composable () -> Unit,
    internet: @Composable () -> Unit,
    providers: @Composable () -> Unit,
    assistantInvocation: String?,
    updates: @Composable () -> Unit,
    assistant: @Composable () -> Unit,
) {
    var destination by rememberSaveable { mutableStateOf(Destination.Home) }
    var animate by rememberSaveable { mutableStateOf(true) }
    var preview by rememberSaveable { mutableStateOf(CoreState.Idle) }
    var lastAssistantInvocation by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(assistantInvocation) {
        if (assistantInvocation != null && assistantInvocation != lastAssistantInvocation) {
            lastAssistantInvocation = assistantInvocation
            destination = Destination.Home
        }
    }

    br.com.jarvis.vision.DocumentExport(vision.queries)
    val scanner by vision.controls.collectAsStateWithLifecycle()
    if (scanner.open) {
        br.com.jarvis.vision.VisionScreen(vision, chatState.voice.phase == br.com.jarvis.VoicePhase.Listening,
            chatState.busy, chat::askCamera) {
            if (chatState.voice.phase == br.com.jarvis.VoicePhase.Idle) onStartVoice() else chat.stopVoice()
        }
        return
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Abyss)) {
        val expanded = maxWidth >= 840.dp
        val homeHeight = (maxHeight - if (expanded) 56.dp else 136.dp).coerceAtLeast(0.dp)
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
                                TextButton(onClick = vision::open, modifier = Modifier.weight(1f)) {
                                    Text(stringResource(br.com.jarvis.vision.R.string.vision_title))
                                }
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
                            TextButton(onClick = vision::open) {
                                Text(stringResource(br.com.jarvis.vision.R.string.vision_title))
                            }
                            Destination.entries.forEach { item ->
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
                        if (current != Destination.Home) {
                            Text(stringResource(current.label), style = MaterialTheme.typography.headlineMedium)
                        }
                        if(chatState.voice.listeningStop) Text(stringResource(R.string.lab_listening_stop))
                        when (current) {
                            Destination.Home -> HomeScreen(
                                homeState, animate, onAcknowledge, onRetry, chatState, onStartVoice, chat::stopVoice,
                                chat::allowSystemRecognition,
                                modifier = if (homeState == HomeState.Home) Modifier.heightIn(min = homeHeight) else Modifier,
                            )
                            Destination.Chat -> LocalChatScreen(chatState, chat, onStartVoice)
                            Destination.Skills -> NativeSkills(chatState, chat::testTool, chat::stopVoice)
                            Destination.Devices -> devices()
                            Destination.Computers -> ComputersScreen()
                            Destination.Intelligence -> IntelligenceScreen(chat) { destination = it }
                            Destination.Integrations -> Integrations { command ->
                                chat.edit(command)
                                destination = Destination.Chat
                            }
                            Destination.Organization -> OrganizationScreen(chat)
                            Destination.Memories -> memories()
                            Destination.Settings -> {
                                providers()
                                SettingsScreen(animate, onAnimate = { animate = it })
                                VoiceSettings(chatState, chat)
                                assistant()
                                internet()
                                updates()
                            }
                            Destination.VoiceLab -> VoiceLabScreen(chatState)
                            Destination.Diagnostics -> {
                                HealthScreen { destination = it }
                                DiagnosticsScreen(homeState, preview, animate, onPreview = { preview = it })
                            }
                            Destination.More -> MoreScreen(accent, appearanceError, onAccent, onOpen = { destination = it })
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
            color = if (active) MaterialTheme.colorScheme.primary else Steel,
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
private fun MoreScreen(accent: JarvisAccent, appearanceError: Boolean, onAccent: (JarvisAccent) -> Unit, onOpen: (Destination) -> Unit) {
    JarvisPanel {
        Text(stringResource(R.string.appearance_title), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            JarvisAccent.entries.forEach { option ->
                FilterChip(
                    selected = option == accent,
                    onClick = { onAccent(option) },
                    label = { Text(stringResource(option.label)) },
                    leadingIcon = {
                        Box(Modifier.width(12.dp).heightIn(min = 12.dp)
                            .background(option.color, androidx.compose.foundation.shape.CircleShape))
                    },
                )
            }
        }
        if (appearanceError) Text(stringResource(R.string.appearance_save_error), color = MaterialTheme.colorScheme.error)
    }
    var filter by rememberSaveable { mutableStateOf("") }
    androidx.compose.material3.OutlinedTextField(filter,{filter=it.take(80)},label={Text(stringResource(R.string.lab_search))})
    val labels=androidx.compose.ui.res.stringArrayResource(R.array.lab_keywords)
    secondaryDestinations.forEachIndexed { index,item ->
        if(!br.com.jarvis.utility.normalize(stringResource(item.label)+" "+labels[index])
            .contains(br.com.jarvis.utility.normalize(filter))) return@forEachIndexed
        JarvisPanel(onClick = { onOpen(item) }) {
            Text(stringResource(item.label), style = MaterialTheme.typography.titleMedium)
        }
    }
}
