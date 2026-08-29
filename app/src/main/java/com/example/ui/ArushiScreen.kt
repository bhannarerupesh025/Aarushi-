package com.example.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.bridge.AppActionBridge
import com.example.ui.components.ContactDisambiguationDialog
import com.example.ui.components.ConversationFeed
import com.example.ui.components.QuickPromptBar
import com.example.ui.components.StatusHeader
import com.example.ui.components.VoiceControlBottomBar
import com.example.ui.components.VoiceOrbVisualizer
import com.example.ui.theme.DarkBackground
import com.example.viewmodel.ArushiViewModel
import com.example.viewmodel.AssistantStatus

@Composable
fun ArushiScreen(
    viewModel: ArushiViewModel = viewModel()
) {
    val context = LocalContext.current
    val status by viewModel.status.collectAsState()
    val statusMessage by viewModel.statusMessage.collectAsState()
    val detectedLanguage by viewModel.detectedLanguage.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val visualizerAmplitude by viewModel.visualizerAmplitude.collectAsState()
    val liveTranscript by viewModel.liveUserTranscript.collectAsState()
    val contactChoices by viewModel.contactChoices.collectAsState()

    // Permissions launcher
    val permissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissionsMap ->
        val recordAudioGranted = permissionsMap[Manifest.permission.RECORD_AUDIO] ?: false
        if (recordAudioGranted) {
            viewModel.startListening()
        }
    }

    fun checkAndRequestPermissions(onGranted: () -> Unit) {
        val audioGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        val contactsGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

        val callGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        if (audioGranted && contactsGranted && callGranted) {
            onGranted()
        } else {
            permissionsLauncher.launch(
                arrayOf(
                    Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.READ_CONTACTS,
                    Manifest.permission.CALL_PHONE
                )
            )
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = DarkBackground,
        bottomBar = {
            VoiceControlBottomBar(
                status = status,
                onMicClick = {
                    checkAndRequestPermissions {
                        viewModel.toggleListening()
                    }
                },
                onInterruptClick = {
                    viewModel.interruptAiAudio()
                },
                onSendText = { text ->
                    viewModel.processUserInput(text)
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(DarkBackground)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // Header with status & language indicator
                StatusHeader(
                    status = status,
                    statusMessage = statusMessage,
                    detectedLanguage = detectedLanguage,
                    onClearChat = { viewModel.clearChat() }
                )

                // Central Voice Orb
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    VoiceOrbVisualizer(
                        status = status,
                        amplitude = visualizerAmplitude,
                        onClick = {
                            checkAndRequestPermissions {
                                viewModel.toggleListening()
                            }
                        }
                    )
                }

                // Quick Prompt Chips
                QuickPromptBar(
                    onPromptSelected = { prompt ->
                        viewModel.processUserInput(prompt)
                    }
                )

                Spacer(modifier = Modifier.height(4.dp))

                // Real-time Conversation Feed
                ConversationFeed(
                    messages = messages,
                    liveTranscript = liveTranscript,
                    onActionClicked = { action ->
                        when (action.actionType) {
                            "openWhatsApp" -> AppActionBridge.openWhatsApp(context)
                            "openApp" -> action.details?.let { AppActionBridge.openApp(context, it) }
                            "openUrl" -> action.details?.let { AppActionBridge.openUrl(context, it) }
                            "makeCall" -> action.details?.let { AppActionBridge.makeCall(context, it) }
                            "callContact" -> action.details?.let { AppActionBridge.callContact(context, it) }
                        }
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            // Contact Disambiguation Dialog if multiple contacts matched
            contactChoices?.let { choices ->
                ContactDisambiguationDialog(
                    contacts = choices,
                    onSelectContact = { selected ->
                        viewModel.selectContactToCall(selected)
                    },
                    onDismiss = {
                        viewModel.dismissContactChoices()
                    }
                )
            }
        }
    }
}
