package com.ex.customai.presentation.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.ex.customai.data.preferences.AppPreferencesStore
import com.ex.customai.data.provider.ProviderConfig
import com.ex.customai.data.provider.ProviderConfigStore
import com.ex.customai.data.provider.ProviderApiClient
import com.ex.customai.data.provider.ProviderApiResult
import com.ex.customai.data.provider.ChatTurn
import com.ex.customai.data.provider.ChatAttachment
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URI
import java.util.UUID

@Composable
fun ChatScreen() {
    val context = LocalContext.current
    val store = remember(context) { ProviderConfigStore(context) }
    val apiClient = remember { ProviderApiClient() }
    val scope = rememberCoroutineScope()
    var prompt by remember { mutableStateOf("") }
    var providers by remember { mutableStateOf<List<ProviderConfig>>(emptyList()) }
    var isSending by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var turns by remember { mutableStateOf<List<ChatTurn>>(emptyList()) }
    var selectedAttachments by remember { mutableStateOf<List<ChatAttachment>>(emptyList()) }
    var showModelManager by remember { mutableStateOf(false) }
    val attachmentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val loaded = uris.mapNotNull { uri -> readChatAttachment(context, uri) }
        val unsupported = uris.size - loaded.size
        selectedAttachments = (selectedAttachments + loaded).take(MAX_CHAT_ATTACHMENTS)
        statusMessage = when {
            unsupported > 0 -> "$unsupported file(s) could not be read or exceeded the size limit."
            selectedAttachments.isNotEmpty() -> "${selectedAttachments.size} attachment(s) ready."
            else -> null
        }
    }
    var activeConversationId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(store) {
        runCatching { store.load() }.onSuccess { providers = it }
            .onFailure { statusMessage = it.message ?: "Could not load providers." }
        val historyStore = ConversationHistoryStore(context)
        activeConversationId = historyStore.activeId()
        activeConversationId?.let { conversationId ->
            turns = runCatching { historyStore.loadConversation(conversationId) }.getOrDefault(emptyList())
        }
    }
    val activeProvider = providers.firstOrNull { it.isDefault } ?: providers.firstOrNull()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 12.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = {
                    scope.launch {
                        ConversationHistoryStore(context).clearActive()
                        turns = emptyList()
                        activeConversationId = null
                        selectedAttachments = emptyList()
                    }
                },
            ) {
                Icon(Icons.Outlined.Add, contentDescription = "New chat", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            }
            AssistChip(
                onClick = { showModelManager = true },
                label = { Text(activeProvider?.modelId?.ifBlank { "Choose model" } ?: "Set up provider") },
                leadingIcon = { Icon(Icons.Outlined.CloudQueue, contentDescription = null, modifier = Modifier.size(18.dp)) },
            )
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (turns.isEmpty()) Column(
                modifier = Modifier.fillMaxWidth().align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(34.dp))
                }
                Spacer(Modifier.height(20.dp))
                Text("What can I help with?", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Connect an AI provider to start a conversation. Your keys stay on this device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(22.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FeatureSuggestion("Brainstorm", Icons.Outlined.AutoAwesome)
                    FeatureSuggestion("Analyze image", Icons.Outlined.Image)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 12.dp),
                ) {
                    items(turns.size) { index ->
                        val turn = turns[index]
                        val isAssistant = turn.role == "assistant"
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isAssistant) MaterialTheme.colorScheme.surfaceVariant
                                else MaterialTheme.colorScheme.primaryContainer,
                            ),
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(if (isAssistant) "D-AI" else "You", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                ChatMessageContent(
                                    content = turn.content,
                                    onStatusMessage = { statusMessage = it },
                                )
                            }
                        }
                    }
                    if (isSending) item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Generating response…", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f)),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Message D-AI…") },
                    minLines = 1,
                    maxLines = 4,
                    shape = RoundedCornerShape(18.dp),
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                val text = prompt.trim()
                                val provider = activeProvider
                                when {
                                    text.isBlank() && selectedAttachments.isEmpty() -> statusMessage = "Tulis pesan atau lampirkan file terlebih dahulu."
                                    provider == null -> statusMessage = "Tambahkan provider di Settings sebelum memulai chat."
                                    provider.modelId.isBlank() -> statusMessage = "Pilih model dari Settings > Edit provider > Fetch models."
                                    isSending -> Unit
                                    else -> {
                                        isSending = true
                                        statusMessage = "Mengirim ke ${provider.modelId}…"
                                        prompt = ""
                                        val outgoing = turns + ChatTurn("user", text, selectedAttachments)
                                        turns = outgoing
                                        selectedAttachments = emptyList()
                                        val conversationId = activeConversationId ?: java.util.UUID.randomUUID().toString()
                                        activeConversationId = conversationId
                                        scope.launch {
                                            apiClient.sendChat(provider, outgoing)
                                                .onSuccess { answer ->
                                                    turns = outgoing + ChatTurn("assistant", answer)
                                                    runCatching { ConversationHistoryStore(context).save(conversationId, turns) }
                                                    statusMessage = null
                                                }
                                                .onFailure { failure ->
                                                    turns = turns.dropLast(1)
                                                    selectedAttachments = outgoing.lastOrNull()?.attachments.orEmpty()
                                                    if (turns.isNotEmpty()) runCatching { ConversationHistoryStore(context).save(conversationId, turns) }
                                                    prompt = text
                                                    statusMessage = "Error: ${failure.message ?: "Request gagal."}"
                                                }
                                            isSending = false
                                        }
                                    }
                                }
                            },
                            enabled = !isSending,
                        ) {
                            if (isSending) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            else Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Send message")
                        }
                    },
                )
                statusMessage?.let { message ->
                    Text(
                        message,
                        color = if (message.startsWith("Error")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                if (selectedAttachments.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        items(selectedAttachments.size) { index ->
                            val attachment = selectedAttachments[index]
                            AssistChip(
                                onClick = { selectedAttachments = selectedAttachments.filterNot { it == attachment } },
                                label = { Text("${attachment.fileName} ×") },
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "Keystore encrypted",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(
                        onClick = {
                            attachmentPicker.launch(arrayOf("*/*"))
                        },
                        enabled = !isSending && selectedAttachments.size < MAX_CHAT_ATTACHMENTS,
                    ) {
                        Icon(Icons.Outlined.AttachFile, contentDescription = "Upload file", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    if (showModelManager) {
        ModelManagerDialog(
            providers = providers,
            onDismiss = { showModelManager = false },
            onSaveProviders = { updated ->
                scope.launch {
                    runCatching { store.save(updated) }
                        .onSuccess { providers = updated }
                }
            },
            apiClient = apiClient,
        )
    }
}

private sealed interface MessageBlock {
    data class TextBlock(val text: String) : MessageBlock
    data class CodeBlock(val language: String, val code: String) : MessageBlock
}

private fun parseMessageBlocks(content: String): List<MessageBlock> {
    val blocks = mutableListOf<MessageBlock>()
    val regex = Regex("```([a-zA-Z0-9_+#-]*)\\n?([\\s\\S]*?)```")
    var lastIndex = 0

    for (match in regex.findAll(content)) {
        if (match.range.first > lastIndex) {
            val textPart = content.substring(lastIndex, match.range.first)
            if (textPart.isNotBlank()) {
                blocks.add(MessageBlock.TextBlock(textPart))
            }
        }
        val lang = match.groupValues[1].trim().ifBlank { "code" }
        val code = match.groupValues[2].trimEnd()
        blocks.add(MessageBlock.CodeBlock(lang, code))
        lastIndex = match.range.first + match.value.length
    }

    if (lastIndex < content.length) {
        val remaining = content.substring(lastIndex)
        if (remaining.isNotBlank()) {
            blocks.add(MessageBlock.TextBlock(remaining))
        }
    }

    if (blocks.isEmpty() && content.isNotBlank()) {
        blocks.add(MessageBlock.TextBlock(content))
    }

    return blocks
}

@Composable
private fun ChatMessageContent(
    content: String,
    onStatusMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val blocks = remember(content) { parseMessageBlocks(content) }

    Column(modifier = Modifier.padding(top = 5.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MessageBlock.TextBlock -> {
                    Text(
                        text = block.text,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                is MessageBlock.CodeBlock -> {
                    CodeBlockCard(
                        language = block.language,
                        code = block.code,
                        onCopy = {
                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                            val clip = android.content.ClipData.newPlainText(block.language, block.code)
                            clipboard.setPrimaryClip(clip)
                            onStatusMessage("Copied ${block.language} code to clipboard!")
                        },
                        onDownload = {
                            val status = downloadCodeFile(context, block.language, block.code)
                            onStatusMessage(status)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CodeBlockCard(
    language: String,
    code: String,
    onCopy: () -> Unit,
    onDownload: () -> Unit,
) {
    val scrollState = rememberScrollState()

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = language.uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = onCopy,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentCopy,
                            contentDescription = "Copy code",
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Copy", style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(
                        onClick = onDownload,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = "Download code",
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Download", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scrollState)
                    .padding(12.dp),
            ) {
                Text(
                    text = code,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

private fun downloadCodeFile(context: android.content.Context, language: String, code: String): String {
    val extension = when (language.lowercase()) {
        "kotlin", "kt" -> "kt"
        "java" -> "java"
        "python", "py" -> "py"
        "javascript", "js" -> "js"
        "typescript", "ts" -> "ts"
        "json" -> "json"
        "xml" -> "xml"
        "html" -> "html"
        "css" -> "css"
        "cpp", "c++" -> "cpp"
        "c" -> "c"
        "cs", "csharp" -> "cs"
        "swift" -> "swift"
        "dart" -> "dart"
        "sh", "bash" -> "sh"
        "sql" -> "sql"
        "yaml", "yml" -> "yml"
        else -> "txt"
    }
    val fileName = "code_${System.currentTimeMillis()}.$extension"

    return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val contentValues = android.content.ContentValues().apply {
            put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
        if (uri != null) {
            resolver.openOutputStream(uri)?.use { output ->
                output.write(code.toByteArray(Charsets.UTF_8))
            }
            "Saved to Downloads: $fileName"
        } else {
            "Failed to save file."
        }
    } else {
        @Suppress("DEPRECATION")
        val downloadsDir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
        if (!downloadsDir.exists()) downloadsDir.mkdirs()
        val file = java.io.File(downloadsDir, fileName)
        file.writeText(code, Charsets.UTF_8)
        "Saved to Downloads: $fileName"
    }
}

private const val MAX_CHAT_ATTACHMENTS = 4
private const val ACTIVE_CONVERSATION_KEY = "active_chat_conversation_id"
private const val MAX_ATTACHMENT_BYTES = 8 * 1024 * 1024

private fun readChatAttachment(context: android.content.Context, uri: Uri): ChatAttachment? {
    return runCatching {
        val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
        val size = context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        if (size > MAX_ATTACHMENT_BYTES) return null
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(8192)
            var totalRead = 0
            var read: Int
            while (input.read(chunk).also { read = it } != -1) {
                totalRead += read
                if (totalRead > MAX_ATTACHMENT_BYTES) return null
                buffer.write(chunk, 0, read)
            }
            buffer.toByteArray()
        } ?: return null
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: "attachment"
        ChatAttachment(name, mimeType, Base64.encodeToString(bytes, Base64.NO_WRAP))
    }.getOrNull()
}

private data class SavedConversation(
    val id: String,
    val title: String,
    val preview: String,
    val messages: List<ChatTurn>,
)

private class ConversationHistoryStore(context: android.content.Context) {
    private val preferences = context.applicationContext.getSharedPreferences("chat_history", android.content.Context.MODE_PRIVATE)

    suspend fun activeId(): String? = withContext(Dispatchers.IO) {
        preferences.getString(ACTIVE_CONVERSATION_KEY, null)
    }

    suspend fun clearActive() = withContext(Dispatchers.IO) {
        preferences.edit().remove(ACTIVE_CONVERSATION_KEY).apply()
    }

    suspend fun setActive(id: String) = withContext(Dispatchers.IO) {
        preferences.edit().putString(ACTIVE_CONVERSATION_KEY, id).commit()
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        val existing = preferences.getString("conversations", "[]") ?: "[]"
        val stored = org.json.JSONArray(existing)
        val result = org.json.JSONArray()
        for (index in 0 until stored.length()) {
            val item = stored.getJSONObject(index)
            if (item.optString("id") != id) result.put(item)
        }
        val editor = preferences.edit().putString("conversations", result.toString())
        if (preferences.getString(ACTIVE_CONVERSATION_KEY, null) == id) {
            editor.remove(ACTIVE_CONVERSATION_KEY)
        }
        editor.commit()
    }

    suspend fun loadConversation(conversationId: String): List<ChatTurn> = withContext(Dispatchers.IO) {
        val list = runCatching { load() }.getOrDefault(emptyList())
        list.firstOrNull { it.id == conversationId }?.messages.orEmpty()
    }

    suspend fun load(): List<SavedConversation> = withContext(Dispatchers.IO) {
        val raw = preferences.getString("conversations", "[]") ?: "[]"
        val array = org.json.JSONArray(raw)
        List(array.length()) { index ->
            val item = array.getJSONObject(index)
            val messagesJson = item.optJSONArray("messages") ?: org.json.JSONArray()
            val messages = List(messagesJson.length()) { messageIndex ->
                val message = messagesJson.getJSONObject(messageIndex)
                ChatTurn(message.optString("role"), message.optString("content"))
            }
            SavedConversation(
                id = item.optString("id"),
                title = item.optString("title", "Conversation"),
                preview = item.optString("preview"),
                messages = messages,
            )
        }
    }

    suspend fun save(id: String, messages: List<ChatTurn>) = withContext(Dispatchers.IO) {
        if (messages.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        val userFirst = messages.firstOrNull { it.role == "user" }?.content.orEmpty()
        val conversation = org.json.JSONObject()
            .put("id", id)
            .put("title", userFirst.take(48).ifBlank { "Conversation" })
            .put("preview", messages.lastOrNull()?.content.orEmpty().take(120))
            .put("updatedAt", now)
            .put("messages", org.json.JSONArray().apply {
                messages.forEach { turn -> put(org.json.JSONObject().put("role", turn.role).put("content", turn.content)) }
            })
        val existing = preferences.getString("conversations", "[]") ?: "[]"
        val stored = org.json.JSONArray(existing)
        val result = org.json.JSONArray().put(conversation)
        for (index in 0 until stored.length()) {
            val item = stored.getJSONObject(index)
            if (item.optString("id") != id) result.put(item)
        }
        check(preferences.edit()
            .putString("conversations", result.toString())
            .putString(ACTIVE_CONVERSATION_KEY, id)
            .commit()) {
            "Could not save chat history."
        }
    }
}

@Composable
private fun FeatureSuggestion(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    AssistChip(onClick = { }, label = { Text(label) }, leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) })
}

@Composable
fun ExploreScreen() {
    ScreenContainer(title = "Explore", subtitle = "Tools for your ideas") {
        InfoCard(
            icon = Icons.Outlined.AutoAwesome,
            title = "One workspace, many models",
            description = "Connect a compatible provider and choose the model that fits your task.",
        )
        InfoCard(
            icon = Icons.Outlined.Tune,
            title = "Make it yours",
            description = "Add custom endpoints and tune model settings when provider setup is ready.",
        )
    }
}

@Composable
fun HistoryScreen() {
    val context = LocalContext.current
    val store = remember(context) { ConversationHistoryStore(context) }
    val scope = rememberCoroutineScope()
    var history by remember { mutableStateOf<List<SavedConversation>>(emptyList()) }
    var isLoaded by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(store) {
        history = runCatching { store.load() }.getOrDefault(emptyList())
        isLoaded = true
    }

    ScreenContainer(title = "History", subtitle = "Your conversations, all in one place") {
        when {
            !isLoaded -> Text("Loading history…", style = MaterialTheme.typography.bodyMedium)
            history.isEmpty() -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No conversations yet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text("Send a message in Chat to save conversation history.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxSize()) {
                items(history.size) { index ->
                    val conversation = history[index]
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                scope.launch {
                                    store.setActive(conversation.id)
                                    feedback = "Conversation '${conversation.title}' loaded. Switch to Chat tab to open."
                                }
                            },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(conversation.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(conversation.preview, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 5.dp))
                                Text("${conversation.messages.size} messages", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
                            }
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        store.delete(conversation.id)
                                        history = store.load()
                                        feedback = "Conversation deleted."
                                    }
                                },
                            ) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Delete conversation", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
    }

    feedback?.let { message ->
        AlertDialog(
            onDismissRequest = { feedback = null },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { feedback = null }) { Text("OK") } },
        )
    }
}

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val store = remember(context) { ProviderConfigStore(context) }
    val scope = rememberCoroutineScope()
    var providers by remember { mutableStateOf<List<ProviderConfig>>(emptyList()) }
    var isLoaded by remember { mutableStateOf(false) }
    var showProviderEditor by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<ProviderConfig?>(null) }
    var pendingDelete by remember { mutableStateOf<ProviderConfig?>(null) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var apiCheckInProgress by remember { mutableStateOf(false) }
    var fetchingModels by remember { mutableStateOf(false) }
    var apiCheckMessage by remember { mutableStateOf<String?>(null) }
    var fetchedModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedFetchedModel by remember { mutableStateOf<String?>(null) }
    var showModelManager by remember { mutableStateOf(false) }
    var showPreferences by remember { mutableStateOf(false) }
    var showPrivacyData by remember { mutableStateOf(false) }
    val apiClient = remember { ProviderApiClient() }

    LaunchedEffect(store) {
        runCatching { store.load() }
            .onSuccess { providers = it }
            .onFailure { feedback = it.message ?: "Provider configuration could not be loaded." }
        isLoaded = true
    }

    ScreenContainer(title = "Settings", subtitle = "Configure your D-AI workspace") {
        Button(
            onClick = {
                editingProvider = null
                showProviderEditor = true
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.Add, contentDescription = null)
            Text("  Add provider")
        }

        if (!isLoaded) {
            Text("Loading providers…", style = MaterialTheme.typography.bodyMedium)
        } else if (providers.isEmpty()) {
            Text(
                "No providers configured. Add a provider to connect your AI API.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        } else {
            providers.forEach { provider ->
                ProviderCard(
                    provider = provider,
                    onMakeDefault = {
                        val updated = providers.map { it.copy(isDefault = it.id == provider.id) }
                        scope.launch {
                            runCatching { store.save(updated) }
                                .onSuccess {
                                    providers = updated
                                    feedback = "${provider.name} is now the default provider."
                                }
                                .onFailure { feedback = it.message ?: "Could not save provider." }
                        }
                    },
                    onEdit = {
                        editingProvider = provider
                        showProviderEditor = true
                    },
                    onDelete = { pendingDelete = provider },
                    onTestApi = {
                        if (!apiCheckInProgress) {
                            apiCheckInProgress = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { apiClient.testConnection(provider) }
                                apiCheckMessage = when (result) {
                                    is ProviderApiResult.Success -> result.message
                                    is ProviderApiResult.Failure -> result.message
                                }
                                apiCheckInProgress = false
                            }
                        }
                    },
                    onFetchModels = {
                        if (!fetchingModels) {
                            fetchingModels = true
                            scope.launch {
                                val result = apiClient.fetchModels(provider)
                                result.onSuccess { models ->
                                    fetchedModels = models
                                    selectedFetchedModel = provider.id
                                    apiCheckMessage = "Fetched ${models.size} model(s) for ${provider.name}."
                                }.onFailure { error ->
                                    apiCheckMessage = error.message ?: "Could not fetch models."
                                }
                                fetchingModels = false
                            }
                        }
                    },
                )
            }
        }

        if (fetchedModels.isNotEmpty()) {
            Text("Fetched models", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(fetchedModels.size) { index ->
                    val model = fetchedModels[index]
                    AssistChip(
                        onClick = {
                            val providerId = selectedFetchedModel
                            val provider = providers.firstOrNull { it.id == providerId }
                            if (provider != null) {
                                val updated = providers.map {
                                    if (it.id == provider.id) it.copy(modelId = model) else it
                                }
                                scope.launch {
                                    runCatching { store.save(updated) }
                                        .onSuccess {
                                            providers = updated
                                            feedback = "Default model set to $model."
                                            fetchedModels = emptyList()
                                        }
                                        .onFailure { feedback = it.message ?: "Could not save model." }
                                }
                            }
                        },
                        label = { Text(model) },
                    )
                }
            }
        }
        apiCheckMessage?.let { message ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(message, modifier = Modifier.padding(14.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
        InfoCard(
            icon = Icons.Outlined.AutoAwesome,
            title = "Model manager",
            description = "Choose models and manage capability settings.",
            onClick = { showModelManager = true },
        )
        InfoCard(
            icon = Icons.Outlined.Tune,
            title = "Preferences",
            description = "Appearance, chat behavior, and generation defaults.",
            onClick = { showPreferences = true },
        )
        InfoCard(
            icon = Icons.Outlined.Lock,
            title = "Privacy & data",
            description = "Provider API keys are encrypted with Android Keystore.",
            onClick = { showPrivacyData = true },
        )
    }

    if (showProviderEditor) {
        ProviderEditorDialog(
            provider = editingProvider,
            onDismiss = { showProviderEditor = false },
            apiClient = apiClient,
            onSave = { updated ->
                val isNew = providers.none { it.id == updated.id }
                val shouldBeDefault = providers.isEmpty() || updated.isDefault
                val saved = (providers.filterNot { it.id == updated.id } + updated.copy(isDefault = shouldBeDefault))
                    .map { item -> if (shouldBeDefault) item.copy(isDefault = item.id == updated.id) else item }
                scope.launch {
                    runCatching { store.save(saved) }
                        .onSuccess {
                            providers = saved
                            showProviderEditor = false
                            editingProvider = null
                            feedback = if (isNew) "Provider added." else "Provider updated."
                        }
                        .onFailure { feedback = it.message ?: "Could not save provider." }
                }
            },
        )
    }

    if (showModelManager) {
        ModelManagerDialog(
            providers = providers,
            onDismiss = { showModelManager = false },
            onSaveProviders = { updated ->
                scope.launch {
                    runCatching { store.save(updated) }
                        .onSuccess {
                            providers = updated
                            feedback = "Model configuration saved."
                        }
                        .onFailure { feedback = it.message ?: "Could not save models." }
                }
            },
            apiClient = apiClient,
        )
    }

    if (showPreferences) {
        PreferencesDialog(
            context = context,
            onDismiss = { showPreferences = false },
        )
    }

    if (showPrivacyData) {
        PrivacyDataDialog(
            context = context,
            onDismiss = { showPrivacyData = false },
        )
    }

    pendingDelete?.let { provider ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete ${provider.name}?") },
            text = { Text("This provider configuration and its saved API key will be deleted from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    val remaining = providers.filterNot { it.id == provider.id }
                    val corrected = if (provider.isDefault && remaining.isNotEmpty()) {
                        remaining.mapIndexed { index, item -> item.copy(isDefault = index == 0) }
                    } else remaining
                    scope.launch {
                        runCatching { store.save(corrected) }
                            .onSuccess {
                                providers = corrected
                                feedback = "Provider deleted."
                                pendingDelete = null
                            }
                            .onFailure { feedback = it.message ?: "Could not delete provider." }
                    }
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            },
        )
    }

    feedback?.let { message ->
        AlertDialog(
            onDismissRequest = { feedback = null },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { feedback = null }) { Text("OK") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelManagerDialog(
    providers: List<ProviderConfig>,
    onDismiss: () -> Unit,
    onSaveProviders: (List<ProviderConfig>) -> Unit,
    apiClient: ProviderApiClient,
) {
    val scope = rememberCoroutineScope()
    var currentProviders by remember { mutableStateOf(providers) }
    var selectedProviderId by remember { mutableStateOf(currentProviders.firstOrNull { it.isDefault }?.id ?: currentProviders.firstOrNull()?.id) }
    var newModelInput by remember { mutableStateOf("") }
    var isFetching by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    val activeProvider = currentProviders.firstOrNull { it.id == selectedProviderId }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Model Manager", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (currentProviders.isEmpty()) {
                    Text("No providers available. Please add a provider first in Settings.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text("Select Provider", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(currentProviders.size) { index ->
                            val provider = currentProviders[index]
                            FilterChip(
                                selected = provider.id == selectedProviderId,
                                onClick = { selectedProviderId = provider.id },
                                label = { Text(provider.name) },
                            )
                        }
                    }

                    activeProvider?.let { provider ->
                        val allModels = (listOf(provider.modelId) + provider.availableModels)
                            .filter(String::isNotBlank).distinct()

                        Text("Active Model: ${provider.modelId.ifBlank { "None selected" }}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)

                        if (allModels.isNotEmpty()) {
                            Text("Available Models:", style = MaterialTheme.typography.labelMedium)
                            LazyColumn(modifier = Modifier.heightIn(max = 160.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(allModels.size) { index ->
                                    val model = allModels[index]
                                    val isCurrentModel = model == provider.modelId
                                    Card(
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            val updated = currentProviders.map { p ->
                                                if (p.id == provider.id) p.copy(modelId = model) else p
                                            }
                                            currentProviders = updated
                                            onSaveProviders(updated)
                                        },
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isCurrentModel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                        ),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                if (isCurrentModel) Icon(Icons.Outlined.Check, contentDescription = "Active", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                                Text(model, style = MaterialTheme.typography.bodyMedium, fontWeight = if (isCurrentModel) FontWeight.Bold else FontWeight.Normal)
                                            }
                                            if (!isCurrentModel) {
                                                IconButton(
                                                    onClick = {
                                                        val updatedAvailable = provider.availableModels.filterNot { it == model }
                                                        val updated = currentProviders.map { p ->
                                                            if (p.id == provider.id) p.copy(availableModels = updatedAvailable) else p
                                                        }
                                                        currentProviders = updated
                                                        onSaveProviders(updated)
                                                    },
                                                    modifier = Modifier.size(24.dp),
                                                ) {
                                                    Icon(Icons.Outlined.Delete, contentDescription = "Remove model", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = newModelInput,
                                onValueChange = { newModelInput = it },
                                modifier = Modifier.weight(1f),
                                label = { Text("Add model ID") },
                                singleLine = true,
                            )
                            Button(
                                onClick = {
                                    val input = newModelInput.trim()
                                    if (input.isNotBlank()) {
                                        val updatedAvailable = (provider.availableModels + input).distinct()
                                        val newDefaultModel = if (provider.modelId.isBlank()) input else provider.modelId
                                        val updated = currentProviders.map { p ->
                                            if (p.id == provider.id) p.copy(availableModels = updatedAvailable, modelId = newDefaultModel) else p
                                        }
                                        currentProviders = updated
                                        onSaveProviders(updated)
                                        newModelInput = ""
                                    }
                                },
                                enabled = newModelInput.isNotBlank(),
                            ) {
                                Text("Add")
                            }
                        }

                        Button(
                            onClick = {
                                isFetching = true
                                scope.launch {
                                    val res = apiClient.fetchModels(provider)
                                    res.onSuccess { models ->
                                        val updatedAvailable = (provider.availableModels + models).distinct()
                                        val newModelId = if (provider.modelId.isBlank() && models.isNotEmpty()) models.first() else provider.modelId
                                        val updated = currentProviders.map { p ->
                                            if (p.id == provider.id) p.copy(availableModels = updatedAvailable, modelId = newModelId) else p
                                        }
                                        currentProviders = updated
                                        onSaveProviders(updated)
                                        statusMsg = "Fetched ${models.size} models."
                                    }.onFailure { err ->
                                        statusMsg = "Error: ${err.message}"
                                    }
                                    isFetching = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isFetching,
                        ) {
                            if (isFetching) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Text("Fetch models from API")
                        }
                    }
                }
                statusMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )
}

@Composable
private fun PreferencesDialog(
    context: android.content.Context,
    onDismiss: () -> Unit,
) {
    val preferencesStore = remember(context) { AppPreferencesStore(context) }
    var preferences by remember { mutableStateOf(preferencesStore.load()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Preferences", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                OutlinedTextField(
                    value = preferences.systemPrompt,
                    onValueChange = { preferences = preferences.copy(systemPrompt = it) },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Default System Prompt") },
                    minLines = 2,
                    maxLines = 4,
                )

                Column {
                    Text("Temperature: ${String.format(java.util.Locale.US, "%.1f", preferences.temperature)}", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = preferences.temperature,
                        onValueChange = { preferences = preferences.copy(temperature = it) },
                        valueRange = 0f..1f,
                        steps = 9,
                    )
                }

                OutlinedTextField(
                    value = preferences.maxTokens.toString(),
                    onValueChange = { input ->
                        val tokens = input.filter { it.isDigit() }.toIntOrNull() ?: preferences.maxTokens
                        preferences = preferences.copy(maxTokens = tokens)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Max Output Tokens") },
                    singleLine = true,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Save Chat History", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = preferences.saveChatHistory,
                        onCheckedChange = { preferences = preferences.copy(saveChatHistory = it) },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Auto-scroll Chat", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = preferences.autoScrollChat,
                        onCheckedChange = { preferences = preferences.copy(autoScrollChat = it) },
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    preferencesStore.save(preferences)
                    onDismiss()
                },
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun PrivacyDataDialog(
    context: android.content.Context,
    onDismiss: () -> Unit,
) {
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Privacy & Data", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("API Key Encryption", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Provider API keys are securely encrypted using 256-bit AES-GCM with keys backed by Android Keystore. Ciphertext is stored safely in app-private preferences.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Local Storage", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "All conversation history and settings are stored locally on your device and are never sent to external servers other than your configured AI providers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Button(
                    onClick = { showClearHistoryConfirm = true },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Outlined.Delete, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Clear All Chat History")
                }

                statusMsg?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )

    if (showClearHistoryConfirm) {
        AlertDialog(
            onDismissRequest = { showClearHistoryConfirm = false },
            title = { Text("Clear Chat History?") },
            text = { Text("This will delete all saved chat history from your device. This action cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val prefs = context.applicationContext.getSharedPreferences("chat_history", android.content.Context.MODE_PRIVATE)
                        prefs.edit().clear().apply()
                        showClearHistoryConfirm = false
                        statusMsg = "Chat history cleared."
                    },
                ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistoryConfirm = false }) { Text("Cancel") }
            },
        )
    }
}

private fun defaultModelsEndpoint(template: String): String = when (template) {
    "OpenAI", "OpenAI Compatible API", "Anthropic Compatible API" -> "/v1/models"
    "Google Gemini" -> "/v1beta/models"
    else -> ""
}

private fun buildProviderDraft(
    existing: ProviderConfig?,
    name: String,
    template: String,
    baseUrl: String,
    apiKey: String,
    chatEndpoint: String,
    modelId: String,
    modelsEndpoint: String,
): ProviderConfig = ProviderConfig(
    id = existing?.id ?: "provider-test",
    name = name.trim(),
    template = template,
    baseUrl = baseUrl.trim().trimEnd('/'),
    apiKey = apiKey.trim(),
    chatEndpoint = chatEndpoint.trim(),
    modelId = modelId.trim(),
    isDefault = existing?.isDefault ?: false,
    modelsEndpoint = modelsEndpoint.trim(),
    availableModels = existing?.availableModels.orEmpty(),
)

private fun validateProviderDraft(provider: ProviderConfig): String? {
    val uri = runCatching { URI(provider.baseUrl) }.getOrNull()
    return when {
        provider.name.isBlank() -> "Provider name is required."
        uri == null || !uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank() ->
            "Enter a valid HTTPS Base URL."
        provider.chatEndpoint.isBlank() -> "Chat endpoint is required."
        provider.chatEndpoint.startsWith("//") || provider.chatEndpoint.contains("\\") ->
            "Chat endpoint must be a path or relative URL."
        else -> null
    }
}

@Composable
private fun ProviderEditorDialog(
    provider: ProviderConfig?,
    onDismiss: () -> Unit,
    apiClient: ProviderApiClient,
    onSave: (ProviderConfig) -> Unit,
) {
    val isEditing = provider != null
    val scope = rememberCoroutineScope()
    var name by remember(provider?.id) { mutableStateOf(provider?.name.orEmpty()) }
    var template by remember(provider?.id) { mutableStateOf(provider?.template ?: "OpenAI Compatible API") }
    var baseUrl by remember(provider?.id) { mutableStateOf(provider?.baseUrl.orEmpty()) }
    var apiKey by remember(provider?.id) { mutableStateOf(provider?.apiKey.orEmpty()) }
    var chatEndpoint by remember(provider?.id) { mutableStateOf(provider?.chatEndpoint ?: "/v1/chat/completions") }
    var modelId by remember(provider?.id) { mutableStateOf(provider?.modelId.orEmpty()) }
    var modelsEndpoint by remember(provider?.id) { mutableStateOf(provider?.modelsEndpoint?.ifBlank { defaultModelsEndpoint(provider.template) } ?: defaultModelsEndpoint(template)) }
    var showApiKey by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var apiCheckInProgress by remember { mutableStateOf(false) }
    var modelsInProgress by remember { mutableStateOf(false) }
    var apiCheckMessage by remember { mutableStateOf<String?>(null) }
    var availableModels by remember { mutableStateOf<List<String>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEditing) "Edit provider" else "Add provider") },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    ProviderTemplateField(
                        value = template,
                        expanded = false,
                        onValueChange = { selectedTemplate ->
                            template = selectedTemplate
                            modelsEndpoint = defaultModelsEndpoint(selectedTemplate)
                            chatEndpoint = when (selectedTemplate) {
                                "Google Gemini" -> "/v1beta/models/{model}:generateContent"
                                "Anthropic Compatible API" -> "/v1/messages"
                                else -> "/v1/chat/completions"
                            }
                        },
                    )
                }
                item {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Provider name") },
                        singleLine = true,
                    )
                }
                item {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("API base URL") },
                        placeholder = { Text("https://api.example.com") },
                        singleLine = true,
                    )
                }
                item {
                    OutlinedTextField(
                        value = chatEndpoint,
                        onValueChange = { chatEndpoint = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Chat endpoint") },
                        placeholder = { Text("/v1/chat/completions") },
                        singleLine = true,
                    )
                }
                item {
                    OutlinedTextField(
                        value = modelsEndpoint,
                        onValueChange = { modelsEndpoint = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Models endpoint") },
                        placeholder = { Text("/v1/models") },
                        singleLine = true,
                    )
                }
                item {
                    OutlinedTextField(
                        value = modelId,
                        onValueChange = { modelId = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Model ID (optional)") },
                        singleLine = true,
                    )
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                error = null
                                val draft = buildProviderDraft(provider, name, template, baseUrl, apiKey, chatEndpoint, modelId, modelsEndpoint)
                                val validationError = validateProviderDraft(draft)
                                if (validationError != null) {
                                    error = validationError
                                } else {
                                    apiCheckInProgress = true
                                    apiCheckMessage = null
                                    scope.launch {
                                        val result = apiClient.testConnection(draft)
                                        apiCheckMessage = when (result) {
                                            is ProviderApiResult.Success -> result.message
                                            is ProviderApiResult.Failure -> result.message
                                        }
                                        apiCheckInProgress = false
                                    }
                                }
                            },
                            enabled = !apiCheckInProgress && !modelsInProgress,
                            modifier = Modifier.weight(1f),
                        ) {
                            if (apiCheckInProgress) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Text("Test API")
                        }
                        OutlinedButton(
                            onClick = {
                                error = null
                                val draft = buildProviderDraft(provider, name, template, baseUrl, apiKey, chatEndpoint, modelId, modelsEndpoint)
                                val validationError = validateProviderDraft(draft)
                                if (validationError != null) {
                                    error = validationError
                                } else {
                                    modelsInProgress = true
                                    apiCheckMessage = null
                                    scope.launch {
                                        apiClient.fetchModels(draft)
                                            .onSuccess { models ->
                                                availableModels = models
                                                apiCheckMessage = "Fetched ${models.size} models. Select one, then save the provider."
                                            }
                                            .onFailure { apiCheckMessage = it.message ?: "Could not fetch models." }
                                        modelsInProgress = false
                                    }
                                }
                            },
                            enabled = !apiCheckInProgress && !modelsInProgress,
                            modifier = Modifier.weight(1f),
                        ) {
                            if (modelsInProgress) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Text("Fetch models")
                        }
                    }
                }
                if (availableModels.isNotEmpty()) {
                    item {
                        Text("Available models (tap to select)", style = MaterialTheme.typography.labelLarge)
                    }
                    items(availableModels.size) { index ->
                        val model = availableModels[index]
                        AssistChip(
                            onClick = { modelId = model },
                            label = { Text(model) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                apiCheckMessage?.let { message ->
                    item {
                        Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item {
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("API key (optional)") },
                        singleLine = true,
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            TextButton(onClick = { showApiKey = !showApiKey }) {
                                Text(if (showApiKey) "Hide" else "Show")
                            }
                        },
                    )
                }
                error?.let { message ->
                    item {
                        Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val trimmedName = name.trim()
                val trimmedBaseUrl = baseUrl.trim().trimEnd('/')
                val endpoint = chatEndpoint.trim()
                val uri = runCatching { URI(trimmedBaseUrl) }.getOrNull()
                when {
                    trimmedName.isBlank() -> error = "Provider name is required."
                    uri == null || uri.scheme !in setOf("https", "http") || uri.host.isNullOrBlank() ->
                        error = "Enter a valid API base URL starting with https:// (or http:// for a local development server)."
                    endpoint.isBlank() -> error = "Chat endpoint is required."
                    endpoint.startsWith("//") || endpoint.contains("\\") -> error = "Chat endpoint must be a path or a relative URL."
                    else -> onSave(
                        ProviderConfig(
                            id = provider?.id ?: UUID.randomUUID().toString(),
                            name = trimmedName,
                            template = template,
                            baseUrl = trimmedBaseUrl,
                            apiKey = apiKey.trim(),
                            chatEndpoint = endpoint,
                            modelId = modelId.trim(),
                            isDefault = provider?.isDefault ?: false,
                            modelsEndpoint = modelsEndpoint.trim(),
                            availableModels = if (availableModels.isNotEmpty()) availableModels else provider?.availableModels.orEmpty(),
                        ),
                    )
                }
            }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun ProviderTemplateField(
    value: String,
    expanded: Boolean,
    onValueChange: (String) -> Unit,
) {
    var isExpanded by remember { mutableStateOf(expanded) }
    val templates = listOf(
        "OpenAI Compatible API",
        "OpenAI",
        "Anthropic Compatible API",
        "Google Gemini",
        "Custom REST API",
    )
    Box {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Provider template") },
            readOnly = true,
            trailingIcon = {
                TextButton(onClick = { isExpanded = true }) { Text("Choose") }
            },
        )
        DropdownMenu(expanded = isExpanded, onDismissRequest = { isExpanded = false }) {
            templates.forEach { template ->
                DropdownMenuItem(
                    text = { Text(template) },
                    onClick = {
                        onValueChange(template)
                        when (template) {
                            "Anthropic Compatible API" -> Unit
                            "Google Gemini" -> Unit
                            else -> Unit
                        }
                        isExpanded = false
                    },
                )
            }
        }
    }
}

@Composable
private fun ProviderCard(
    provider: ProviderConfig,
    onMakeDefault: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onTestApi: () -> Unit,
    onFetchModels: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CloudQueue, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(provider.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${provider.template} • ${provider.modelId.ifBlank { "No model selected" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (provider.isDefault) {
                    Icon(Icons.Outlined.Star, contentDescription = "Default provider", tint = MaterialTheme.colorScheme.primary)
                }
            }
            Text(
                provider.baseUrl,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 36.dp, top = 6.dp),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onTestApi) { Text("Test API") }
                TextButton(onClick = onFetchModels) { Text("Fetch models") }
                if (!provider.isDefault) {
                    TextButton(onClick = onMakeDefault) { Text("Set default") }
                }
                TextButton(onClick = onEdit) {
                    Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Edit")
                }
                TextButton(onClick = onDelete) {
                    Icon(Icons.Outlined.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" Delete")
                }
            }
        }
    }
}

@Composable
private fun ScreenContainer(
    title: String,
    subtitle: String,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 22.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 18.dp))
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun InfoCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit = {},
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Column(modifier = Modifier.padding(start = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
}
