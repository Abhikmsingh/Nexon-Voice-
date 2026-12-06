package com.example.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Newspaper
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.SportsScore
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.AssistantStatus
import com.example.model.NexonUiState
import com.example.model.QuickPrompt
import com.example.model.QuickPromptIcon
import com.example.model.VoiceInputMode
import com.example.model.VoiceLanguage
import com.example.model.WebSource
import com.example.ui.components.NexonAcousticOrb
import com.example.ui.components.NexonReplyCard
import com.example.ui.components.NexonSettingsSheet
import com.example.ui.components.UserMessageBubble
import com.example.ui.theme.ThemeMode
import com.example.viewmodel.NexonViewModel
import kotlinx.coroutines.launch
import java.util.Locale

private val QUICK_PROMPTS = listOf(
    QuickPrompt(R.string.prompt_news_label, R.string.prompt_news_query, QuickPromptIcon.NEWS),
    QuickPrompt(R.string.prompt_tech_label, R.string.prompt_tech_query, QuickPromptIcon.TECH),
    QuickPrompt(R.string.prompt_markets_label, R.string.prompt_markets_query, QuickPromptIcon.MARKETS),
    QuickPrompt(R.string.prompt_science_label, R.string.prompt_science_query, QuickPromptIcon.SCIENCE),
    QuickPrompt(R.string.prompt_sports_label, R.string.prompt_sports_query, QuickPromptIcon.SPORTS)
)

@Composable
fun NexonScreen(
    viewModel: NexonViewModel
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()

    var inputText by rememberSaveable { mutableStateOf("") }
    var showSettings by rememberSaveable { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.onMicPermissionResult(isGranted)
    }

    val triggerOrbAction: () -> Unit = {
        keyboardController?.hide()
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.onOrbClicked(
            hasAudioPermission = hasPermission,
            requestPermission = {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        )
    }

    val isDarkTheme = when (uiState.settings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val copiedMessage = stringResource(R.string.copied_feedback)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Atmospheric backdrop layer
        if (isDarkTheme) {
            Image(
                painter = painterResource(id = R.drawable.img_nexon_backdrop_1796584240031),
                contentDescription = stringResource(R.string.cd_nexon_backdrop),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(if (uiState.messages.isEmpty()) 0.42f else 0.18f)
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.background.copy(alpha = 0.72f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0.56f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0.94f)
                            )
                        )
                    )
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                                MaterialTheme.colorScheme.background,
                                MaterialTheme.colorScheme.background
                            )
                        )
                    )
            )
        }

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.navigationBarsPadding()
                )
            },
            topBar = {
                NexonTopBar(
                    uiState = uiState,
                    onToggleAutoSpeak = { viewModel.toggleAutoSpeak() },
                    onNewChat = { viewModel.clearConversation() },
                    onOpenSettings = { showSettings = true }
                )
            },
            bottomBar = {
                NexonBottomDock(
                    uiState = uiState,
                    inputText = inputText,
                    onInputChange = { inputText = it },
                    onSend = {
                        val trimmed = inputText.trim()
                        if (trimmed.isNotEmpty()) {
                            inputText = ""
                            keyboardController?.hide()
                            viewModel.sendTextPrompt(trimmed)
                        }
                    },
                    onOrbClick = triggerOrbAction,
                    onCancelVoice = { viewModel.cancelVoiceInput() },
                    onFinishVoice = { viewModel.finishVoiceInput() },
                    onStopSpeaking = { viewModel.stopSpeaking() },
                    onRetry = { viewModel.retryLastPrompt() },
                    onDismissError = { viewModel.clearError() }
                )
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 720.dp)
                ) {
                    if (uiState.messages.isEmpty()) {
                        NexonVoiceHeroStage(
                            uiState = uiState,
                            onOrbClick = triggerOrbAction,
                            onCycleLanguage = { viewModel.cycleVoiceLanguage() },
                            onToggleHandsFree = {
                                viewModel.setHandsFreeFollowUp(!uiState.settings.handsFreeFollowUp)
                            },
                            onToggleVoiceEngine = { viewModel.toggleVoiceInputMode() },
                            onQuickPromptClick = { query ->
                                keyboardController?.hide()
                                viewModel.sendQuickPrompt(query)
                            }
                        )
                    } else {
                        NexonConversationList(
                            uiState = uiState,
                            onToggleSpeak = { viewModel.toggleSpeakMessage(it) },
                            onCopy = { text ->
                                copyToClipboard(context, text)
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar(copiedMessage)
                                }
                            },
                            onOpenSource = { source -> openExternalUrl(context, source) }
                        )
                    }
                }
            }
        }
    }

    if (showSettings) {
        NexonSettingsSheet(
            settings = uiState.settings,
            availableVoices = uiState.availableVoices,
            hasMessages = uiState.messages.isNotEmpty(),
            onDismiss = { showSettings = false },
            onAutoSpeakChange = viewModel::setAutoSpeak,
            onHandsFreeChange = viewModel::setHandsFreeFollowUp,
            onWebGroundingChange = viewModel::setWebGroundingEnabled,
            onVoiceLanguageChange = viewModel::setVoiceLanguage,
            onVoiceInputModeChange = viewModel::setVoiceInputMode,
            onSelectedVoiceChange = viewModel::setSelectedVoiceId,
            onTestVoice = viewModel::testVoice,
            onSpeechRateChange = viewModel::setSpeechRate,
            onSpeechPitchChange = viewModel::setSpeechPitch,
            onThemeModeChange = viewModel::setThemeMode,
            onClearConversation = viewModel::clearConversation
        )
    }
}

@Composable
private fun NexonTopBar(
    uiState: NexonUiState,
    onToggleAutoSpeak: () -> Unit,
    onNewChat: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val pulseTransition = rememberInfiniteTransition(label = "status_dot")
    val dotAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "status_dot_alpha"
    )

    val statusText = when {
        uiState.isRecordingAudio -> stringResource(R.string.status_recording_voice)
        uiState.status == AssistantStatus.LISTENING -> stringResource(R.string.status_listening)
        uiState.status == AssistantStatus.SEARCHING_WEB -> stringResource(R.string.status_searching)
        uiState.status == AssistantStatus.THINKING -> stringResource(R.string.status_thinking)
        uiState.status == AssistantStatus.SPEAKING -> stringResource(R.string.status_speaking)
        uiState.status == AssistantStatus.ERROR -> stringResource(R.string.status_error)
        uiState.settings.webGroundingEnabled -> stringResource(R.string.status_ready)
        else -> stringResource(R.string.status_direct_ready)
    }

    val statusColor = when (uiState.status) {
        AssistantStatus.LISTENING -> MaterialTheme.colorScheme.secondary
        AssistantStatus.SEARCHING_WEB, AssistantStatus.THINKING -> MaterialTheme.colorScheme.primary
        AssistantStatus.SPEAKING -> MaterialTheme.colorScheme.secondary
        AssistantStatus.ERROR -> MaterialTheme.colorScheme.error
        AssistantStatus.IDLE -> if (uiState.settings.webGroundingEnabled) {
            MaterialTheme.colorScheme.secondary
        } else {
            MaterialTheme.colorScheme.primary
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusColor.copy(alpha = dotAlpha))
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(
                onClick = onToggleAutoSpeak,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("top_voice_output_toggle")
            ) {
                Icon(
                    imageVector = if (uiState.settings.autoSpeak) {
                        Icons.AutoMirrored.Rounded.VolumeUp
                    } else {
                        Icons.AutoMirrored.Rounded.VolumeOff
                    },
                    contentDescription = stringResource(R.string.cd_toggle_voice_output),
                    tint = if (uiState.settings.autoSpeak) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }

            if (uiState.messages.isNotEmpty()) {
                IconButton(
                    onClick = onNewChat,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("new_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddComment,
                        contentDescription = stringResource(R.string.cd_new_chat),
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("settings_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = stringResource(R.string.cd_settings),
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
        }
    }
}

@Composable
private fun NexonVoiceHeroStage(
    uiState: NexonUiState,
    onOrbClick: () -> Unit,
    onCycleLanguage: () -> Unit,
    onToggleHandsFree: () -> Unit,
    onToggleVoiceEngine: () -> Unit,
    onQuickPromptClick: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Spacer(modifier = Modifier.weight(0.4f, fill = true))

        NexonAcousticOrb(
            status = uiState.status,
            audioLevel = uiState.audioLevel,
            onClick = onOrbClick,
            size = 188.dp,
            testTagName = "hero_voice_orb"
        )

        Spacer(modifier = Modifier.height(20.dp))

        val hintText = when {
            uiState.isRecordingAudio -> {
                val mins = uiState.recordingDurationSeconds / 60
                val secs = uiState.recordingDurationSeconds % 60
                val timeStr = String.format(Locale.US, "%d:%02d", mins, secs)
                "${stringResource(R.string.mic_recording_hint)} · $timeStr"
            }
            uiState.status == AssistantStatus.LISTENING -> if (uiState.partialTranscript.isNotBlank()) {
                "\"${uiState.partialTranscript}\""
            } else {
                stringResource(R.string.mic_listening_hint)
            }
            uiState.status == AssistantStatus.SPEAKING -> stringResource(R.string.mic_stop_speaking)
            uiState.status == AssistantStatus.SEARCHING_WEB || uiState.status == AssistantStatus.THINKING ->
                stringResource(R.string.mic_processing_hint)
            else -> stringResource(R.string.mic_tap_to_speak)
        }

        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.primary.copy(
                    alpha = if (uiState.status == AssistantStatus.LISTENING) 0.55f else 0.25f
                )
            )
        ) {
            Text(
                text = hintText,
                style = MaterialTheme.typography.labelLarge,
                color = if (uiState.status == AssistantStatus.LISTENING) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.primary
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Quick Voice Control Pills (Language · Hands-Free · Voice Engine)
        val languageLabel = when (uiState.settings.voiceLanguage) {
            VoiceLanguage.AUTO -> stringResource(R.string.voice_lang_auto)
            VoiceLanguage.ENGLISH_US -> stringResource(R.string.voice_lang_en_us)
            VoiceLanguage.ENGLISH_IN -> stringResource(R.string.voice_lang_en_in)
            VoiceLanguage.HINDI -> stringResource(R.string.voice_lang_hi)
        }
        val engineLabel = if (uiState.settings.voiceInputMode == VoiceInputMode.GEMINI_AUDIO ||
            !uiState.isSpeechRecognitionAvailable
        ) {
            stringResource(R.string.voice_mode_ai_audio)
        } else {
            stringResource(R.string.voice_mode_live)
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = 4.dp)
        ) {
            item(key = "lang_pill") {
                QuickVoiceControlPill(
                    icon = Icons.Rounded.Translate,
                    label = languageLabel,
                    active = uiState.settings.voiceLanguage != VoiceLanguage.AUTO,
                    onClick = onCycleLanguage,
                    testTagName = "quick_voice_language_pill"
                )
            }
            item(key = "hands_free_pill") {
                QuickVoiceControlPill(
                    icon = Icons.Rounded.Hearing,
                    label = stringResource(R.string.voice_hands_free_pill),
                    active = uiState.settings.handsFreeFollowUp,
                    onClick = onToggleHandsFree,
                    testTagName = "quick_hands_free_pill"
                )
            }
            item(key = "engine_pill") {
                QuickVoiceControlPill(
                    icon = Icons.Rounded.GraphicEq,
                    label = engineLabel,
                    active = uiState.settings.voiceInputMode == VoiceInputMode.GEMINI_AUDIO,
                    onClick = onToggleVoiceEngine,
                    testTagName = "quick_voice_engine_pill"
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = stringResource(R.string.hero_greeting),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(R.string.hero_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 360.dp)
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Quick real-time prompt pills
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 4.dp)
        ) {
            items(QUICK_PROMPTS) { item ->
                val label = stringResource(item.labelRes)
                val query = stringResource(item.queryRes)
                val icon = when (item.icon) {
                    QuickPromptIcon.NEWS -> Icons.Rounded.Newspaper
                    QuickPromptIcon.TECH -> Icons.Rounded.Memory
                    QuickPromptIcon.MARKETS -> Icons.Rounded.TrendingUp
                    QuickPromptIcon.SCIENCE -> Icons.Rounded.RocketLaunch
                    QuickPromptIcon.SPORTS -> Icons.Rounded.SportsScore
                }

                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onQuickPromptClick(query) }
                        .minimumInteractiveComponentSize()
                        .testTag("quick_prompt_${item.icon.name.lowercase()}"),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.weight(0.55f, fill = true))
    }
}

@Composable
private fun QuickVoiceControlPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    testTagName: String
) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .minimumInteractiveComponentSize()
            .testTag(testTagName),
        shape = RoundedCornerShape(999.dp),
        color = if (active) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (active) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            }
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
        }
    }
}

@Composable
private fun NexonConversationList(
    uiState: NexonUiState,
    onToggleSpeak: (com.example.model.ChatMessage) -> Unit,
    onCopy: (String) -> Unit,
    onOpenSource: (WebSource) -> Unit
) {
    val listState = rememberLazyListState()
    val lastTextLength = uiState.messages.lastOrNull()?.text?.length ?: 0

    LaunchedEffect(uiState.messages.size, lastTextLength) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("conversation_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(uiState.messages, key = { it.id }) { message ->
            if (message.isUser) {
                UserMessageBubble(message = message)
            } else {
                NexonReplyCard(
                    message = message,
                    isSpeaking = uiState.speakingMessageId == message.id,
                    onToggleSpeak = { onToggleSpeak(message) },
                    onCopy = { onCopy(message.text) },
                    onOpenSource = onOpenSource
                )
            }
        }
    }
}

@Composable
private fun NexonBottomDock(
    uiState: NexonUiState,
    inputText: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onOrbClick: () -> Unit,
    onCancelVoice: () -> Unit,
    onFinishVoice: () -> Unit,
    onStopSpeaking: () -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
            .imePadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Error banner with transparent Firebase/Speech error feedback
        AnimatedVisibility(
            visible = uiState.errorMessage != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            uiState.errorMessage?.let { errorMsg ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp)
                        .testTag("error_banner"),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = errorMsg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        if (uiState.lastFailedPrompt != null) {
                            TextButton(
                                onClick = onRetry,
                                modifier = Modifier.testTag("retry_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.retry_action),
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismissError,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.dismiss_action),
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Live Gemini Audio Recording Bar (shown on both Hero and Conversation when recording)
        AnimatedVisibility(
            visible = uiState.isRecordingAudio,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            val mins = uiState.recordingDurationSeconds / 60
            val secs = uiState.recordingDurationSeconds % 60
            val durationLabel = String.format(Locale.US, "%d:%02d", mins, secs)

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .testTag("voice_recording_banner"),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.55f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "${stringResource(R.string.status_recording_voice)} · $durationLabel",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onCancelVoice,
                        modifier = Modifier.testTag("cancel_voice_recording_button")
                    ) {
                        Text(text = stringResource(R.string.voice_cancel_recording))
                    }
                    FilledTonalButton(
                        onClick = onFinishVoice,
                        modifier = Modifier.testTag("send_voice_recording_button"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.voice_send_recording),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }

        // Live Listening (STT) / Speaking floating banner when already inside a conversation
        AnimatedVisibility(
            visible = uiState.messages.isNotEmpty() && !uiState.isRecordingAudio &&
                (uiState.status == AssistantStatus.LISTENING || uiState.status == AssistantStatus.SPEAKING),
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = when {
                            uiState.status == AssistantStatus.LISTENING && uiState.partialTranscript.isNotBlank() ->
                                "\"${uiState.partialTranscript}\""
                            uiState.status == AssistantStatus.LISTENING ->
                                stringResource(R.string.mic_listening_hint)
                            else -> stringResource(R.string.status_speaking)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (uiState.status == AssistantStatus.SPEAKING) {
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(
                            onClick = onStopSpeaking,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.StopCircle,
                                contentDescription = stringResource(R.string.cd_stop_speech),
                                tint = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }
        }

        // Command Composer Bar + Compact Voice Orb
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
                tonalElevation = 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (inputText.isEmpty()) {
                            Text(
                                text = stringResource(R.string.input_placeholder),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        BasicTextField(
                            value = inputText,
                            onValueChange = onInputChange,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("prompt_text_input"),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            maxLines = 4,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { onSend() })
                        )
                    }

                    val canSend = inputText.isNotBlank()
                    IconButton(
                        onClick = onSend,
                        enabled = canSend,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("send_prompt_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = stringResource(R.string.cd_send_message),
                            tint = if (canSend) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                            }
                        )
                    }
                }
            }

            NexonAcousticOrb(
                status = uiState.status,
                audioLevel = uiState.audioLevel,
                onClick = onOrbClick,
                size = 56.dp,
                testTagName = "dock_voice_orb"
            )
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("Nexon Reply", text))
}

private fun openExternalUrl(context: Context, source: WebSource) {
    val uri = runCatching { Uri.parse(source.url) }.getOrNull() ?: return
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return
    val intent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
}
