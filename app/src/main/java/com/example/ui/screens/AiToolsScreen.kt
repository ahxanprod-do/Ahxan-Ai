package com.example.ui.screens

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AhxanCatalog
import com.example.data.model.AiModelConfig
import com.example.data.model.AiToolConfig
import com.example.data.model.AiToolSpec
import com.example.data.model.ToolMode
import com.example.ui.components.GlassBadge
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.components.MarkdownRichText
import com.example.ui.components.ShimmerPlaceholder
import com.example.ui.components.copyTextToClipboard
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.VioletAurora
import com.example.ui.viewmodel.ToolExecutionState
import com.example.ui.viewmodel.ToolsViewModel
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AiToolsHubScreen(
    toolsViewModel: ToolsViewModel,
    toolsConfig: List<AiToolConfig>,
    models: List<AiModelConfig>,
    creditsBalance: Long,
    videoUsed: Long = 0L,
    videoLimit: Long = 5L,
    selectedTool: AiToolSpec?,
    onSelectTool: (AiToolSpec?) -> Unit,
    onOpenChatbot: () -> Unit
) {
    if (selectedTool != null) {
        BackHandler {
            toolsViewModel.resetOutput()
            onSelectTool(null)
        }
        val configOverride = toolsConfig.firstOrNull { it.toolId == selectedTool.toolId }
        ToolDetailScreen(
            tool = selectedTool,
            configOverride = configOverride,
            models = models,
            creditsBalance = creditsBalance,
            videoUsed = videoUsed,
            videoLimit = videoLimit,
            viewModel = toolsViewModel,
            onBack = {
                toolsViewModel.resetOutput()
                onSelectTool(null)
            }
        )
        return
    }

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    val categories = remember {
        listOf("All") + AhxanCatalog.tools.map { it.category }.distinct()
    }

    val filteredTools = remember(searchQuery, selectedCategory, toolsConfig) {
        AhxanCatalog.tools.filter { spec ->
            val enabled = toolsConfig.firstOrNull { it.toolId == spec.toolId }?.enabled ?: true
            val matchesCat = selectedCategory == "All" || spec.category == selectedCategory
            val matchesQuery = searchQuery.isBlank() ||
                spec.name.contains(searchQuery, ignoreCase = true) ||
                spec.description.contains(searchQuery, ignoreCase = true)
            enabled && matchesCat && matchesQuery
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(modifier = Modifier.widthIn(max = 900.dp)) {
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("${AhxanCatalog.tools.size} AI Tools Suite", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "$creditsBalance credits • Videos: $videoUsed/$videoLimit",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                GlassBadge(label = "${filteredTools.size} ACTIVE")
            }

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search tools (Video, Image, OCR, Coding...)") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("tools_search_input")
            )

            Spacer(Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(categories) { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 164.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(filteredTools, key = { it.toolId }) { tool ->
                    val cost = toolsConfig.firstOrNull { it.toolId == tool.toolId }?.creditCost
                        ?: tool.defaultCreditCost
                    val isVisualCreative = tool.mode == ToolMode.IMAGE_GEN || tool.mode == ToolMode.VIDEO_GEN
                    GlassCard(
                        borderHighlight = isVisualCreative,
                        onClick = {
                            if (tool.toolId == "ai_chatbot") onOpenChatbot()
                            else {
                                toolsViewModel.resetOutput()
                                onSelectTool(tool)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("tool_card_${tool.toolId}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GlassBadge(
                                label = tool.category,
                                color = if (isVisualCreative) VioletAurora else CyanPulse
                            )
                            Text(
                                text = "$cost cr",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = tool.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = tool.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ToolDetailScreen(
    tool: AiToolSpec,
    configOverride: AiToolConfig?,
    models: List<AiModelConfig>,
    creditsBalance: Long,
    videoUsed: Long = 0L,
    videoLimit: Long = 5L,
    viewModel: ToolsViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by viewModel.executionState.collectAsStateWithLifecycle()

    val defaultModel = configOverride?.assignedModelId ?: tool.defaultModelId
    val creditCost = configOverride?.creditCost ?: tool.defaultCreditCost

    var prompt by remember(tool.toolId) { mutableStateOf("") }
    var selectedModelId by remember(tool.toolId) { mutableStateOf(defaultModel) }
    var attachedBitmap by remember(tool.toolId) { mutableStateOf<Bitmap?>(null) }
    var isDictating by remember { mutableStateOf(false) }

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
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }

    val speechRecognizer = remember(context) {
        if (tool.mode == ToolMode.SPEECH_STT && SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else null
    }
    DisposableEffect(speechRecognizer) {
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { isDictating = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { isDictating = false }
            override fun onError(error: Int) { isDictating = false }
            override fun onResults(results: Bundle?) {
                isDictating = false
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (text.isNotBlank()) {
                    prompt = if (prompt.isBlank()) text else "$prompt $text"
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        onDispose { speechRecognizer?.destroy() }
    }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && speechRecognizer != null) {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            }
            speechRecognizer.startListening(intent)
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            attachedBitmap = runCatching {
                val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, _, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }
                } else {
                    @Suppress("DEPRECATION")
                    MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                }
                val maxSide = maxOf(decoded.width, decoded.height)
                if (maxSide > 1024) {
                    val scale = 1024f / maxSide.toFloat()
                    Bitmap.createScaledBitmap(
                        decoded,
                        (decoded.width * scale).toInt().coerceAtLeast(1),
                        (decoded.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                } else {
                    decoded
                }
            }.getOrNull()
        }
    }

    val textModels = remember(models) {
        models.filter { it.enabled && !it.supportsImageGen }
            .ifEmpty { AhxanCatalog.defaultModels.filter { !it.supportsImageGen } }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier.widthIn(max = 780.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("tool_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to tools")
                    }
                    Column {
                        Text(tool.name, style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = if (tool.mode == ToolMode.VIDEO_GEN) {
                                "$creditsBalance cr left • $creditCost cr • Videos: $videoUsed/$videoLimit"
                            } else {
                                "$creditsBalance credits left • Costs $creditCost cr"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                GlassBadge(
                    label = if (tool.mode == ToolMode.VIDEO_GEN) "Videos $videoUsed/$videoLimit" else tool.category,
                    color = if (tool.mode == ToolMode.VIDEO_GEN) VioletAurora else CyanPulse
                )
            }

            Text(
                text = tool.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (tool.mode != ToolMode.IMAGE_GEN && tool.mode != ToolMode.VIDEO_GEN) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(textModels, key = { it.modelId }) { model ->
                        FilterChip(
                            selected = selectedModelId == model.modelId,
                            onClick = { selectedModelId = model.modelId },
                            label = { Text(model.displayName) }
                        )
                    }
                }
            }

            GlassCard(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    placeholder = { Text(tool.inputHint) },
                    minLines = 4,
                    maxLines = 8,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("tool_prompt_input")
                )

                if (tool.mode == ToolMode.IMAGE_VISION || tool.mode == ToolMode.IMAGE_GEN || tool.mode == ToolMode.VIDEO_GEN) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.testTag("tool_pick_image_button")
                        ) {
                            Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (attachedBitmap == null) "Attach Image" else "Change Image")
                        }
                        if (attachedBitmap != null) {
                            Image(
                                bitmap = attachedBitmap!!.asImageBitmap(),
                                contentDescription = "Selected image",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            IconButton(onClick = { attachedBitmap = null }) {
                                Icon(Icons.Rounded.Clear, contentDescription = "Remove image")
                            }
                        }
                    }
                }

                if (tool.mode == ToolMode.SPEECH_STT) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                                PackageManager.PERMISSION_GRANTED && speechRecognizer != null
                            ) {
                                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                }
                                speechRecognizer.startListening(intent)
                            } else {
                                micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        modifier = Modifier.testTag("tool_dictate_button")
                    ) {
                        Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isDictating) "Listening..." else "Dictate Speech")
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GradientPrimaryButton(
                        text = "Generate",
                        icon = Icons.Rounded.AutoAwesome,
                        enabled = state !is ToolExecutionState.Loading,
                        onClick = {
                            viewModel.runTool(
                                tool = tool,
                                prompt = prompt,
                                modelId = selectedModelId,
                                creditCost = creditCost,
                                attachedBitmap = attachedBitmap
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tool_generate_button")
                    )
                    OutlinedButton(
                        onClick = {
                            prompt = ""
                            attachedBitmap = null
                            viewModel.resetOutput()
                        },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .height(52.dp)
                            .testTag("tool_clear_button")
                    ) {
                        Icon(Icons.Rounded.Clear, contentDescription = "Clear")
                        Spacer(Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
            }

            // Output card
            when (val current = state) {
                ToolExecutionState.Idle -> Unit
                ToolExecutionState.Loading -> {
                    GlassCard(borderHighlight = true, modifier = Modifier.fillMaxWidth()) {
                        val loadingMessage = when (tool.mode) {
                            ToolMode.IMAGE_GEN -> "Synthesizing image via Hugging Face (up to 60s)..."
                            ToolMode.VIDEO_GEN -> "Generating AI Video via Hugging Face (up to 90s)..."
                            else -> "Generating response..."
                        }
                        val isMediaTool = tool.mode == ToolMode.IMAGE_GEN || tool.mode == ToolMode.VIDEO_GEN
                        Text(
                            text = loadingMessage,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(12.dp))
                        ShimmerPlaceholder(height = if (isMediaTool) 220.dp else 120.dp)
                    }
                }
                is ToolExecutionState.Streaming -> {
                    GlassCard(borderHighlight = true, modifier = Modifier.fillMaxWidth()) {
                        MarkdownRichText(markdown = current.text)
                    }
                }
                is ToolExecutionState.TextSuccess -> {
                    GlassCard(borderHighlight = true, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GlassBadge(label = "OUTPUT READY")
                            Row {
                                if (tool.mode == ToolMode.VOICE_TTS) {
                                    IconButton(
                                        onClick = {
                                            tts.speak(current.text, TextToSpeech.QUEUE_FLUSH, null, "tool_tts")
                                        },
                                        modifier = Modifier.testTag("tool_speak_output_button")
                                    ) {
                                        Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Speak output")
                                    }
                                }
                                IconButton(
                                    onClick = { copyTextToClipboard(context, tool.name, current.text) },
                                    modifier = Modifier.testTag("tool_copy_output_button")
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy output")
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        MarkdownRichText(markdown = current.text)
                    }
                }
                is ToolExecutionState.ImageSuccess -> {
                    GlassCard(borderHighlight = true, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Generated Image", style = MaterialTheme.typography.titleMedium)
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val savedPath = saveBitmapToGallery(context, current.bitmap)
                                        Toast.makeText(
                                            context,
                                            if (savedPath != null) "Image saved to $savedPath" else "Could not save image",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("tool_save_image_button")
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Save")
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Image(
                            bitmap = current.bitmap.asImageBitmap(),
                            contentDescription = current.prompt,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                        )
                    }
                }
                is ToolExecutionState.VideoSuccess -> {
                    val videoFile by produceState<File?>(initialValue = null, current.videoBytes) {
                        value = withContext(Dispatchers.IO) {
                            runCatching {
                                val f = File(
                                    context.cacheDir,
                                    "ahxan_ai_video_${current.videoBytes.contentHashCode()}.mp4"
                                )
                                f.writeBytes(current.videoBytes)
                                f
                            }.getOrNull()
                        }
                    }
                    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }

                    GlassCard(borderHighlight = true, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Videocam,
                                    contentDescription = null,
                                    tint = VioletAurora
                                )
                                Column {
                                    Text("Generated AI Video", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "${current.model} • Quota: ${current.videoUsed}/${current.videoLimit}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            GlassBadge(
                                label = "${current.videoUsed}/${current.videoLimit}",
                                color = VioletAurora
                            )
                        }

                        Spacer(Modifier.height(12.dp))
                        if (videoFile == null) {
                            ShimmerPlaceholder(height = 240.dp)
                        } else {
                            AndroidView(
                                factory = { ctx ->
                                    VideoView(ctx).apply {
                                        val controller = MediaController(ctx)
                                        controller.setAnchorView(this)
                                        setMediaController(controller)
                                        setOnPreparedListener { mp: MediaPlayer ->
                                            mp.isLooping = true
                                            start()
                                        }
                                        setVideoURI(Uri.fromFile(videoFile))
                                        videoViewRef = this
                                    }
                                },
                                update = { view ->
                                    videoViewRef = view
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(260.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .testTag("tool_generated_video_player")
                            )
                        }

                        Spacer(Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    videoViewRef?.let { vv ->
                                        vv.seekTo(0)
                                        vv.start()
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("tool_replay_video_button")
                            ) {
                                Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Replay")
                            }
                            OutlinedButton(
                                onClick = {
                                    videoViewRef?.let { vv ->
                                        if (vv.isPlaying) vv.pause() else vv.start()
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("tool_play_pause_video_button")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Play / Pause")
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        GradientPrimaryButton(
                            text = "Save MP4 Video",
                            icon = Icons.Rounded.Download,
                            onClick = {
                                scope.launch {
                                    val savedPath = saveVideoToGallery(context, current.videoBytes)
                                    Toast.makeText(
                                        context,
                                        if (savedPath != null) "Video saved to $savedPath" else "Could not save video",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tool_save_video_button")
                        )
                    }
                }
                is ToolExecutionState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = current.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private suspend fun saveBitmapToGallery(context: Context, bitmap: Bitmap): String? = withContext(Dispatchers.IO) {
    runCatching {
        val fileName = "AhxanAI_Image_${System.currentTimeMillis()}.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/AhxanAI")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching null
            resolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Pictures/AhxanAI"
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: context.filesDir
            val outFile = File(dir, fileName)
            outFile.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            outFile.name
        }
    }.getOrNull()
}

private suspend fun saveVideoToGallery(context: Context, videoBytes: ByteArray): String? = withContext(Dispatchers.IO) {
    runCatching {
        val fileName = "AhxanAI_Video_${System.currentTimeMillis()}.mp4"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/AhxanAI")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return@runCatching null
            resolver.openOutputStream(uri)?.use { out ->
                out.write(videoBytes)
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Movies/AhxanAI"
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
            val outFile = File(dir, fileName)
            outFile.writeBytes(videoBytes)
            outFile.name
        }
    }.getOrNull()
}
