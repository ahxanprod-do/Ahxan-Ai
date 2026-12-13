package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.GlassBadge
import com.example.ui.components.GlassCard
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.VioletAurora
import com.example.ui.viewmodel.VoiceStage
import com.example.ui.viewmodel.VoiceViewModel
import java.util.Locale

@Composable
fun VoiceAssistantScreen(
    viewModel: VoiceViewModel,
    preferredModelId: String,
    creditsBalance: Long,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val stage by viewModel.stage.collectAsStateWithLifecycle()
    val turns by viewModel.turns.collectAsStateWithLifecycle()
    val isMuted by viewModel.isMuted.collectAsStateWithLifecycle()
    val speechRate by viewModel.speechRate.collectAsStateWithLifecycle()
    val speechPitch by viewModel.speechPitch.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()

    var showSettings by remember { mutableStateOf(false) }
    var partialTranscript by remember { mutableStateOf("") }
    var permissionDenied by remember { mutableStateOf(false) }

    val tts = remember(context) {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                instance?.language = Locale.getDefault()
            }
        }
        instance
    }

    DisposableEffect(tts) {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                viewModel.setStage(VoiceStage.SPEAKING)
            }

            override fun onDone(utteranceId: String?) {
                viewModel.setStage(VoiceStage.IDLE)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                viewModel.setStage(VoiceStage.IDLE)
            }
        })
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }

    fun speakReply(text: String) {
        if (isMuted || text.isBlank()) {
            viewModel.setStage(VoiceStage.IDLE)
            return
        }
        tts.setSpeechRate(speechRate)
        tts.setPitch(speechPitch)
        val params = Bundle()
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, params, "ahxan_voice_${System.currentTimeMillis()}")
    }

    val speechRecognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else null
    }

    DisposableEffect(speechRecognizer) {
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                viewModel.setStage(VoiceStage.LISTENING)
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                if (stage == VoiceStage.LISTENING) {
                    viewModel.setStage(VoiceStage.THINKING)
                }
            }

            override fun onError(error: Int) {
                partialTranscript = ""
                viewModel.setStage(VoiceStage.IDLE)
            }

            override fun onResults(results: Bundle?) {
                val spoken = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                partialTranscript = ""
                if (spoken.isNotBlank()) {
                    viewModel.processSpokenQuery(spoken, preferredModelId) { reply ->
                        speakReply(reply)
                    }
                } else {
                    viewModel.setStage(VoiceStage.IDLE)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                partialTranscript = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        onDispose {
            speechRecognizer?.destroy()
        }
    }

    fun startListeningInternal() {
        val sr = speechRecognizer
        if (sr == null) {
            viewModel.setStage(VoiceStage.IDLE)
            return
        }
        tts.stop()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        }
        viewModel.setStage(VoiceStage.LISTENING)
        sr.startListening(intent)
    }

    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDenied = false
            startListeningInternal()
        } else {
            permissionDenied = true
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "voice_orb_pulse")
    val orbScale by pulseTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = if (stage == VoiceStage.IDLE) 1.01f else 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (stage == VoiceStage.LISTENING) 650 else 1200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_scale"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 820.dp)
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("voice_back_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("AhxanAI Voice Core", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "$creditsBalance credits • 2 cr/turn",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row {
                IconButton(
                    onClick = { showSettings = true },
                    modifier = Modifier.testTag("voice_settings_button")
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = "Voice settings")
                }
                IconButton(
                    onClick = { viewModel.clearHistory() },
                    modifier = Modifier.testTag("voice_clear_history_button")
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear voice history")
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Animated Voice Orb
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(196.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(180.dp)
                    .scale(orbScale)
                    .clip(CircleShape)
                    .border(
                        width = 2.dp,
                        brush = Brush.sweepGradient(listOf(CyanPulse, VioletAurora, CyanPulse)),
                        shape = CircleShape
                    )
            )
            Image(
                painter = painterResource(id = R.drawable.img_voice_orb_1797155373360),
                contentDescription = "Voice assistant orb",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(156.dp)
                    .scale(if (stage == VoiceStage.SPEAKING || stage == VoiceStage.LISTENING) orbScale else 1f)
                    .clip(CircleShape)
            )
        }

        GlassBadge(
            label = when (stage) {
                VoiceStage.IDLE -> "READY TO LISTEN"
                VoiceStage.LISTENING -> "LISTENING..."
                VoiceStage.THINKING -> "THINKING WITH GEMINI..."
                VoiceStage.SPEAKING -> "SPEAKING..."
            },
            color = when (stage) {
                VoiceStage.IDLE -> CyanPulse
                VoiceStage.LISTENING -> Color(0xFF10B981)
                VoiceStage.THINKING -> VioletAurora
                VoiceStage.SPEAKING -> Color(0xFF6366F1)
            }
        )

        if (partialTranscript.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "\"$partialTranscript\"",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        if (permissionDenied) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Microphone permission is required for voice input.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        if (errorMessage != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = errorMessage.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        Spacer(Modifier.height(14.dp))

        // Voice Controls Row
        Row(
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    viewModel.toggleMute()
                    if (!isMuted) tts.stop()
                },
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .testTag("voice_mute_button")
            ) {
                Icon(
                    imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = if (isMuted) "Unmute voice" else "Mute voice"
                )
            }

            Surface(
                onClick = {
                    when (stage) {
                        VoiceStage.LISTENING -> speechRecognizer?.stopListening()
                        VoiceStage.SPEAKING -> {
                            tts.stop()
                            viewModel.setStage(VoiceStage.IDLE)
                        }
                        VoiceStage.THINKING -> Unit
                        VoiceStage.IDLE -> {
                            val hasPerm = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasPerm) startListeningInternal()
                            else audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                },
                shape = CircleShape,
                color = if (stage == VoiceStage.LISTENING || stage == VoiceStage.SPEAKING) {
                    MaterialTheme.colorScheme.error
                } else {
                    CyanPulse
                },
                border = BorderStroke(2.dp, Color.White.copy(alpha = 0.45f)),
                modifier = Modifier
                    .size(76.dp)
                    .testTag("voice_mic_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (stage == VoiceStage.LISTENING || stage == VoiceStage.SPEAKING) {
                            Icons.Rounded.Stop
                        } else {
                            Icons.Rounded.Mic
                        },
                        contentDescription = "Microphone control",
                        tint = Color.White,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }

            IconButton(
                onClick = {
                    val lastReply = turns.lastOrNull { it.speaker == "AhxanAI" }?.text
                    if (!lastReply.isNullOrBlank()) speakReply(lastReply)
                },
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .testTag("voice_replay_button")
            ) {
                Icon(Icons.Rounded.Replay, contentDescription = "Replay last response")
            }
        }

        Spacer(Modifier.height(14.dp))

        // Voice conversation transcript
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .widthIn(max = 820.dp),
            contentPadding = PaddingValues(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (turns.isEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Tap the microphone and speak naturally.",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (speechRecognizer == null) {
                                "Speech recognition service is unavailable on this device image; Text-to-Speech and Chat remain active."
                            } else {
                                "Your voice is transcribed on-device, answered by Gemini, and spoken back aloud."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                items(turns, key = { it.id }) { turn ->
                    GlassCard(
                        borderHighlight = turn.speaker == "AhxanAI",
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = turn.speaker,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (turn.speaker == "AhxanAI") CyanPulse else VioletAurora
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(text = turn.text, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }

    if (showSettings) {
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Voice Settings") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Speech Rate: ${"%.2f".format(speechRate)}x")
                    Slider(
                        value = speechRate,
                        onValueChange = { viewModel.setVoiceSettings(it, speechPitch) },
                        valueRange = 0.6f..1.8f
                    )
                    Text("Voice Pitch: ${"%.2f".format(speechPitch)}x")
                    Slider(
                        value = speechPitch,
                        onValueChange = { viewModel.setVoiceSettings(speechRate, it) },
                        valueRange = 0.6f..1.8f
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showSettings = false }) { Text("Done") }
            }
        )
    }
}
