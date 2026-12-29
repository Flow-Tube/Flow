package io.github.aedev.flow.ui.screens.recognition

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.recognition.RecognitionStatus
import io.github.aedev.flow.ui.components.layout.LocalFlowBottomInsets
import io.github.aedev.flow.ui.components.layout.topbar.FlowTopBar
import io.github.aedev.flow.ui.components.shared.FlowStateIcon
import io.github.aedev.flow.ui.components.shared.flowActionShape
import io.github.aedev.flow.ui.utils.rememberPickerLauncher

private val MicButtonSize = 200.dp
private val MicIconSize = 72.dp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RecognitionScreen(
    onBackClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onPlay: (MusicTrack) -> Unit,
    onRadio: (MusicTrack) -> Unit,
    onSearch: (String) -> Unit,
    autoStart: Boolean = false,
    viewModel: RecognitionViewModel = hiltViewModel(),
) {
    val screenState by viewModel.screenState.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()

    var hasPermission by remember { mutableStateOf(viewModel.hasRecordPermission()) }
    val permissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { granted ->
            hasPermission = granted
            if (granted) viewModel.startRecognition()
        }

    var fromFile by rememberSaveable { mutableStateOf(false) }
    val fileLauncher =
        rememberPickerLauncher(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let {
                fromFile = true
                viewModel.recognizeFile(it)
            }
        }

    fun pickFile() {
        runCatching { fileLauncher.launch(arrayOf("audio/*", "video/*")) }
    }

    fun start() {
        fromFile = false
        if (hasPermission) {
            viewModel.startRecognition()
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.clearResultOnEnter()
        if (autoStart && viewModel.status.value is RecognitionStatus.Ready) start()
    }
    LaunchedEffect(status) {
        (status as? RecognitionStatus.Success)?.let { viewModel.onRecognized(it.result) }
    }

    val motion = MaterialTheme.motionScheme
    val micLevel = viewModel.micLevel

    Scaffold(
        topBar = {
            FlowTopBar(
                title = stringResource(R.string.recognize_music),
                onBack = onBackClick,
                actions = {
                    IconButton(onClick = onHistoryClick) {
                        Icon(Icons.Rounded.History, stringResource(R.string.recognition_history))
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0.dp),
    ) { padding ->
        AnimatedContent(
            targetState = screenState,
            contentKey = { it::class },
            transitionSpec = {
                (fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec()))
                    .togetherWith(fadeOut(motion.fastEffectsSpec()) + scaleOut(motion.fastSpatialSpec()))
            },
            label = "recognition_content",
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding),
        ) { state ->
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp)
                        .padding(bottom = LocalFlowBottomInsets.current.contentBottom),
                contentAlignment = Alignment.Center,
            ) {
                when (state) {
                    RecognitionScreenState.Idle -> {
                        RecognitionIdle(
                            onStart = ::start,
                            onPickFile = ::pickFile,
                        )
                    }

                    is RecognitionScreenState.Active -> {
                        RecognitionInProgress(
                            stage = state.stage,
                            level = { micLevel.value },
                            onCancel = viewModel::cancel,
                        )
                    }

                    is RecognitionScreenState.Found -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            RecognitionResultCard(
                                result = state.result,
                                track = state.track,
                                lookingUp = state.lookingUp,
                                onPlay = onPlay,
                                onRadio = onRadio,
                                onSearch = onSearch,
                            )
                            TryAgainButton(onClick = ::start, outlined = true)
                        }
                    }

                    RecognitionScreenState.NoMatch -> {
                        RecognitionMessage(
                            icon = Icons.Rounded.MusicOff,
                            title =
                                stringResource(
                                    if (fromFile) R.string.recognition_file_no_match else R.string.recognition_no_match_hint,
                                ),
                            message = null,
                            onTryAgain = if (fromFile) ::pickFile else ::start,
                        )
                    }

                    is RecognitionScreenState.Failed -> {
                        RecognitionMessage(
                            icon = Icons.Rounded.ErrorOutline,
                            title = stringResource(R.string.recognition_error),
                            message = state.message,
                            onTryAgain = ::start,
                        )
                    }
                }
            }
        }
    }
}

/** The idle mic: the twelve-sided cookie the listening shapes grow from. */
@Composable
private fun RecognitionIdle(
    onStart: () -> Unit,
    onPickFile: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(MicButtonSize)
                    .clip(flowActionShape())
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(onClick = onStart, role = Role.Button),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Mic,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(MicIconSize),
            )
        }
        RecognitionCaption(
            title = stringResource(R.string.tap_to_recognize),
            hint = stringResource(R.string.recognition_hold_near),
        )
        OutlinedButton(onClick = onPickFile, shapes = ButtonDefaults.shapes()) {
            Icon(Icons.Rounded.AudioFile, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.recognition_from_file))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecognitionInProgress(
    stage: RecognitionStage,
    level: () -> Float,
    onCancel: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        RecognitionShapes(stage = stage, level = level, onClick = onCancel)
        RecognitionCaption(
            title =
                stringResource(
                    when (stage) {
                        RecognitionStage.LISTENING -> R.string.listening
                        RecognitionStage.MATCHING -> R.string.processing
                    },
                ),
            hint = stringResource(R.string.recognition_keep_playing),
        )
        OutlinedButton(
            onClick = onCancel,
            shapes = ButtonDefaults.shapes(),
        ) {
            Text(stringResource(R.string.cancel))
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RecognitionMessage(
    icon: ImageVector,
    title: String,
    message: String?,
    onTryAgain: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        FlowStateIcon(icon = icon, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = title,
            style = MaterialTheme.typography.titleLargeEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        if (message != null) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        TryAgainButton(onClick = onTryAgain, outlined = false)
    }
}

@Composable
private fun RecognitionCaption(
    title: String,
    hint: String,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            text = hint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TryAgainButton(
    onClick: () -> Unit,
    outlined: Boolean,
) {
    val content: @Composable RowScope.() -> Unit = {
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = null,
            modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
        Text(stringResource(R.string.try_again))
    }
    val padding = ButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight, hasStartIcon = true)
    if (outlined) {
        OutlinedButton(onClick = onClick, shapes = ButtonDefaults.shapes(), contentPadding = padding, content = content)
    } else {
        Button(onClick = onClick, shapes = ButtonDefaults.shapes(), contentPadding = padding, content = content)
    }
}
