package com.fatnotes.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

private val BgTop = Color(0xFF0B0F19)
private val BgMid = Color(0xFF16223D)
private val CardColor = Color(0xCC131C31)
private val CardBorder = Color(0x26FFFFFF)
private val TextMain = Color(0xFFE5E7EB)
private val TextMuted = Color(0xFF94A3B8)
private val AccentBlue = Color(0xFF60A5FA)
private val AccentPurple = Color(0xFFA78BFA)
private val DangerRed = Color(0xFFF87171)

private val BackgroundBrush = Brush.verticalGradient(listOf(BgTop, BgMid, BgTop))

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FatNotesTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    FatNotesApp()
                }
            }
        }
    }
}

private data class Attachment(val uri: Uri, val name: String)

@Composable
private fun FatNotesApp() {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }

    var showSettings by remember { mutableStateOf(false) }
    // Work is loaded from the device, so an app restart or a return from the
    // home screen keeps the prompt and the generated notes.
    var prompt by remember { mutableStateOf(prefs.prompt) }
    var content by remember { mutableStateOf(prefs.content) }
    var apiKey by remember { mutableStateOf(prefs.customApiKey) }
    var activeModel by remember { mutableStateOf(prefs.activeModel) }
    var isGenerating by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    val attachments = remember { mutableStateListOf<Attachment>() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(prompt) { prefs.prompt = prompt }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri ->
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // Some file providers do not grant long-term access. The file
                // can still be read while the app stays open.
            }
            attachments.add(Attachment(uri, Attachments.displayName(context, uri)))
        }
    }

    fun startGeneration() {
        if (isGenerating) return
        val trimmed = prompt.trim()
        if (trimmed.isEmpty() && attachments.isEmpty()) {
            error = "Write a prompt or attach a PDF or image first."
            return
        }
        error = ""
        status = "Preparing…"
        isGenerating = true
        val picked = attachments.toList()
        val fullPrompt = buildString {
            if (picked.isNotEmpty()) {
                append("The attached file ${if (picked.size == 1) "is" else "pages are"} the source material. ")
            }
            append(trimmed.ifBlank { "Create comprehensive study notes with clear headings, key points, examples and a short summary." })
        }
        scope.launch {
            try {
                val parts = withContext(Dispatchers.IO) {
                    picked.flatMap { file -> Attachments.read(context, file.uri) { message -> status = message } }
                }
                val result = GeminiClient.generate(
                    apiKey = apiKey.ifBlank { GeminiClient.DEFAULT_API_KEY },
                    prompt = fullPrompt,
                    attachments = parts,
                    onStatus = { message -> status = message },
                    onModel = { model ->
                        activeModel = model
                        prefs.activeModel = model
                    },
                )
                content = result
                prefs.content = result
                status = ""
            } catch (e: Exception) {
                error = e.message ?: "Something went wrong."
            } finally {
                isGenerating = false
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(BackgroundBrush)) {
        Crossfade(targetState = showSettings, animationSpec = tween(280), label = "screen") { settingsOpen ->
            if (settingsOpen) {
                SettingsScreen(
                    apiKey = apiKey,
                    onApiKeyChange = { value ->
                        apiKey = value
                        prefs.customApiKey = value
                    },
                    activeModel = activeModel,
                    onBack = { showSettings = false },
                )
            } else {
                HomeScreen(
                    prompt = prompt,
                    onPromptChange = { prompt = it },
                    content = content,
                    activeModel = activeModel,
                    attachments = attachments,
                    isGenerating = isGenerating,
                    status = status,
                    error = error,
                    onAttachClick = { picker.launch(arrayOf("application/pdf", "image/*")) },
                    onRemoveAttachment = { attachment -> attachments.remove(attachment) },
                    onGenerate = { startGeneration() },
                    onClear = {
                        content = ""
                        prefs.content = ""
                        error = ""
                    },
                    onOpenSettings = { showSettings = true },
                )
            }
        }
    }
}

@Composable
private fun HomeScreen(
    prompt: String,
    onPromptChange: (String) -> Unit,
    content: String,
    activeModel: String,
    attachments: List<Attachment>,
    isGenerating: Boolean,
    status: String,
    error: String,
    onAttachClick: () -> Unit,
    onRemoveAttachment: (Attachment) -> Unit,
    onGenerate: () -> Unit,
    onClear: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "FatNotes",
                    color = TextMain,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    text = "AI study notes & question papers",
                    color = TextMuted,
                    fontSize = 12.sp,
                )
            }
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(CardColor)
                    .border(1.dp, CardBorder, RoundedCornerShape(14.dp)),
            ) {
                Icon(Icons.Outlined.Settings, contentDescription = "Settings", tint = TextMain)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            GlassCard {
                Text(
                    text = "What should I make?",
                    color = TextMain,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = prompt,
                    onValueChange = onPromptChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp),
                    shape = RoundedCornerShape(16.dp),
                    placeholder = {
                        Text(
                            "Examples:\n• Study notes for Chapter 3 in simple language\n• 50-mark question paper with marking scheme\n• Stanza-by-stanza poem explanation",
                            color = TextMuted,
                            fontSize = 13.sp,
                        )
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = TextMain,
                        unfocusedTextColor = TextMain,
                        cursorColor = AccentBlue,
                        focusedBorderColor = AccentBlue,
                        unfocusedBorderColor = CardBorder,
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                    ),
                )

                Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x1F60A5FA))
                            .border(1.dp, Color(0x4D60A5FA), RoundedCornerShape(14.dp))
                            .clickable(enabled = !isGenerating) { onAttachClick() }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Icons.Outlined.AttachFile, contentDescription = null, tint = AccentBlue, modifier = Modifier.size(16.dp))
                        Text("Add PDF / Image", color = AccentBlue, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                AnimatedVisibility(
                    visible = attachments.isNotEmpty(),
                    enter = fadeIn(tween(220)) + expandVertically(tween(220)),
                    exit = fadeOut(tween(180)) + shrinkVertically(tween(180)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        attachments.forEach { attachment ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0x14FFFFFF))
                                    .padding(start = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Outlined.Description, contentDescription = null, tint = AccentPurple, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = attachment.name,
                                    color = TextMain,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { onRemoveAttachment(attachment) },
                                    enabled = !isGenerating,
                                ) {
                                    Icon(Icons.Outlined.Close, contentDescription = "Remove file", tint = TextMuted, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }

            val buttonAlpha by animateFloatAsState(
                targetValue = if (isGenerating) 0.6f else 1f,
                animationSpec = tween(200),
                label = "generateButtonAlpha",
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .alpha(buttonAlpha)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brush.horizontalGradient(listOf(Color(0xFF3B82F6), Color(0xFF8B5CF6))))
                    .clickable(enabled = !isGenerating) { onGenerate() },
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (isGenerating) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Text(
                        text = if (isGenerating) "Generating…" else "Generate Notes",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            AnimatedVisibility(
                visible = isGenerating && status.isNotEmpty(),
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(200)),
            ) {
                Text(
                    text = status,
                    color = AccentBlue,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            AnimatedVisibility(
                visible = error.isNotEmpty(),
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(200)),
            ) {
                GlassCard {
                    Text(text = error, color = DangerRed, fontSize = 13.sp)
                }
            }

            if (content.isNotBlank()) {
                ResultCard(content = content, activeModel = activeModel, onClear = onClear)
            } else if (!isGenerating) {
                GlassCard {
                    Text(
                        text = "Your notes will appear here. Write a prompt or attach a PDF or image, then tap Generate Notes.",
                        color = TextMuted,
                        fontSize = 14.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultCard(content: String, activeModel: String, onClear: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Result",
                color = TextMain,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            if (activeModel.isNotBlank()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = GeminiClient.prettyName(activeModel),
                    color = AccentBlue,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x1F60A5FA))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { clipboard.setText(AnnotatedString(content)) }) {
                Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy", tint = TextMuted, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, content)
                }
                context.startActivity(Intent.createChooser(send, "Share notes"))
            }) {
                Icon(Icons.Outlined.Share, contentDescription = "Share", tint = TextMuted, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onClear) {
                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Clear result", tint = TextMuted, modifier = Modifier.size(18.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        SelectionContainer {
            Text(
                text = markdownToAnnotatedString(content),
                color = TextMain,
                fontSize = 15.sp,
                lineHeight = 23.sp,
            )
        }
    }
}

@Composable
private fun SettingsScreen(
    apiKey: String,
    onApiKeyChange: (String) -> Unit,
    activeModel: String,
    onBack: () -> Unit,
) {
    var showKey by remember { mutableStateOf(false) }
    val buildTime = remember { formatBuildTime(BuildConfig.BUILD_TIME) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = TextMain)
            }
            Spacer(Modifier.width(4.dp))
            Text(text = "Settings", color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        }

        GlassCard {
            Text(text = "Gemini API key", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = apiKey,
                onValueChange = onApiKeyChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                placeholder = { Text("Using the built-in key", color = TextMuted, fontSize = 13.sp) },
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextMain,
                    unfocusedTextColor = TextMain,
                    cursorColor = AccentBlue,
                    focusedBorderColor = AccentBlue,
                    unfocusedBorderColor = CardBorder,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                ),
            )
            TextButton(onClick = { showKey = !showKey }) {
                Text(if (showKey) "Hide key" else "Show key", color = AccentBlue, fontSize = 13.sp)
            }
            Text(
                text = "Get a free key at aistudio.google.com/app/apikey. Leave this empty to use the built-in key.",
                color = TextMuted,
                fontSize = 12.sp,
            )
        }

        GlassCard {
            Text(text = "AI model", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            InfoRow(
                label = "Status",
                value = if (activeModel.isBlank()) "Automatic (best free model)" else "Using ${GeminiClient.prettyName(activeModel)}",
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Models tried in order: " + GeminiClient.MODEL_PREFERENCE.joinToString(", ") { GeminiClient.prettyName(it) },
                color = TextMuted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }

        GlassCard {
            Text(text = "App info", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            InfoRow(label = "Version", value = "v${BuildConfig.VERSION_NAME} (native Android)")
            Spacer(Modifier.height(6.dp))
            InfoRow(label = "Updated", value = buildTime)
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Brush.horizontalGradient(listOf(Color(0xFF3B82F6), Color(0xFF8B5CF6))))
                .clickable { onBack() },
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "Done", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text = label, color = TextMuted, fontSize = 13.sp)
        Spacer(Modifier.width(12.dp))
        Text(text = value, color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun GlassCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(CardColor)
            .border(1.dp, CardBorder, RoundedCornerShape(22.dp))
            .padding(16.dp),
        content = content,
    )
}

private fun formatBuildTime(iso: String): String {
    return try {
        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val date = parser.parse(iso) ?: return iso
        val output = SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault())
        output.format(date)
    } catch (_: Exception) {
        iso
    }
}
