package com.overlayai.app

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.Shapes
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val AppBg = Color(0xFF000000)
private val DrawerBg = Color(0xFF202020)
private val Surface1 = Color(0xFF111111)
private val Surface2 = Color(0xFF242424)
private val Surface3 = Color(0xFF383838)
private val SendBlue = Color(0xFF203A63)
private val MainText = Color(0xFFF4F4F5)
private val MutedText = Color(0xFFA5A6AA)
private val Danger = Color(0xFFDF6268)

data class ChatItem(val id: String, val messages: List<String>, val title: String = "", val pinned: Boolean = false, val createdAt: Long = System.currentTimeMillis(), val updatedAt: Long = System.currentTimeMillis())

private const val VERSION_MARKER = "[[OVERLAYAI_VERSIONS]]"
private fun messageVersions(raw: String): List<String> {
    if (!raw.startsWith("U|" + VERSION_MARKER)) return listOf(raw.removePrefix("U|").substringBefore("\n\n[Files:"))
    val payload = raw.removePrefix("U|" + VERSION_MARKER).substringBefore("\n\n[Files:")
    return runCatching {
        val array = JSONArray(payload)
        (0 until array.length()).map { array.getString(it) }.ifEmpty { listOf("") }
    }.getOrDefault(listOf(""))
}
private fun messageFiles(raw: String): String {
    val files = raw.substringAfter("\n\n[Files:", "")
    return if (files.isEmpty()) "" else "\n\n[Files:" + files
}
private fun encodeMessageVersions(versions: List<String>, files: String): String =
    "U|" + VERSION_MARKER + JSONArray(versions).toString() + files

private const val AI_VERSION_MARKER = "[[OVERLAYAI_AI_VERSIONS]]"
private fun assistantMessageVersions(raw: String): List<String> {
    if (!raw.startsWith("A|" + AI_VERSION_MARKER)) return listOf(raw.removePrefix("A|"))
    return runCatching {
        val array = JSONArray(raw.removePrefix("A|" + AI_VERSION_MARKER))
        (0 until array.length()).map { array.getString(it) }.ifEmpty { listOf("") }
    }.getOrDefault(listOf(""))
}
private fun encodeAssistantVersions(versions: List<String>): String =
    "A|" + AI_VERSION_MARKER + JSONArray(versions).toString()

@Composable
private fun TypingIndicator() {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "typing")
    val a by transition.animateFloat(0.25f, 1f, androidx.compose.animation.core.infiniteRepeatable(tween(420), repeatMode = androidx.compose.animation.core.RepeatMode.Reverse), label = "a")
    val b by transition.animateFloat(0.25f, 1f, androidx.compose.animation.core.infiniteRepeatable(tween(420, delayMillis = 140), repeatMode = androidx.compose.animation.core.RepeatMode.Reverse), label = "b")
    val d by transition.animateFloat(0.25f, 1f, androidx.compose.animation.core.infiniteRepeatable(tween(420, delayMillis = 280), repeatMode = androidx.compose.animation.core.RepeatMode.Reverse), label = "c")
    Row(Modifier.padding(start = 2.dp).clip(RoundedCornerShape(18.dp)).background(Surface1).padding(horizontal = 15.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(a, b, d).forEach { alpha -> Box(Modifier.size(7.dp).clip(CircleShape).background(MainText.copy(alpha = alpha))) }
    }
}

@Composable
private fun AnimatedAnswerText(text: String) {
    var visible by remember(text) { mutableIntStateOf(0) }
    val lines = remember(text) { text.split("\\n") }
    LaunchedEffect(text) {
        visible = 0
        for (i in lines.indices) {
            visible = i + 1
            kotlinx.coroutines.delay(65)
        }
    }
    Text(lines.take(visible).joinToString("\\n"), color = MainText, fontSize = 15.sp, lineHeight = 23.sp)
}


class MainActivity : ComponentActivity() {
    private fun processAuthCallback(uri: Uri?) {
        SupabaseAuth.handleAuthCallback(this, uri) { success ->
            runOnUiThread {
                if (success) {
                    setIntent(Intent(this, MainActivity::class.java))
                    recreate()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        processAuthCallback(intent.data)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        processAuthCallback(intent?.data)
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        window.decorView.systemUiVisibility = 0
        setContent { OverlayApp(this) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OverlayApp(context: Context) {
    val prefs = remember { context.getSharedPreferences("overlayai", Context.MODE_PRIVATE) }
    var chats by remember {
        mutableStateOf(runCatching {
            val a = JSONArray(prefs.getString("chats", "[]"))
            (0 until a.length()).map { i ->
                val o = a.getJSONObject(i)
                val m = o.getJSONArray("messages")
                ChatItem(o.getString("id"), (0 until m.length()).map { m.getString(it) }.filter { it.startsWith("U|") || it.startsWith("A|") }, o.optString("title", ""), o.optBoolean("pinned", false), o.optLong("createdAt", System.currentTimeMillis()), o.optLong("updatedAt", o.optLong("createdAt", System.currentTimeMillis())))
            }
        }.getOrDefault(emptyList()))
    }
    val authScope = rememberCoroutineScope()
    val cloudSyncMutex = remember { kotlinx.coroutines.sync.Mutex() }
    fun writeLocalChats(next: List<ChatItem>) {
        chats = next
        val a = JSONArray()
        next.forEach { chat -> a.put(JSONObject().put("id", chat.id).put("messages", JSONArray(chat.messages)).put("title", chat.title).put("pinned", chat.pinned).put("createdAt", chat.createdAt).put("updatedAt", chat.updatedAt)) }
        prefs.edit().putString("chats", a.toString()).apply()
    }
    fun saveChats(next: List<ChatItem>) {
        val removedIds = chats.map { it.id }.toSet() - next.map { it.id }.toSet()
        val stamped = next.map { chat ->
            val previous = chats.firstOrNull { it.id == chat.id }
            if (previous == null || previous != chat) chat.copy(updatedAt = System.currentTimeMillis()) else chat
        }
        writeLocalChats(stamped)
        if (!prefs.getString("supabase_access_token", null).isNullOrBlank()) {
            authScope.launch {
                cloudSyncMutex.lock()
                try {
                    val merged = withContext(Dispatchers.IO) { SupabaseChats.sync(context, stamped, removedIds) }
                    if (merged != null) writeLocalChats(merged)
                } finally {
                    cloudSyncMutex.unlock()
                }
            }
        }
    }

    val existingInstall = remember { prefs.contains("chats") || prefs.contains("username") || prefs.contains("model") }
    val showAuthIntro = remember { !prefs.getBoolean("auth_intro_done", false) && !existingInstall }
    var page by remember { mutableStateOf(if (showAuthIntro) "authWelcome" else "chat") }
    var authEmail by remember { mutableStateOf("") }
    var authPassword by remember { mutableStateOf("") }
    var authConfirmPassword by remember { mutableStateOf("") }
    var authIsLogin by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf("") }
    var authLoading by remember { mutableStateOf(false) }
    var isSending by remember { mutableStateOf(false) }
    var feedbackByMessage by remember { mutableStateOf(mapOf<String, Int>()) }
    var authUserEmail by remember { mutableStateOf(prefs.getString("auth_email", "") ?: "") }
    var drawer by remember { mutableStateOf(false) }
    var currentId by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(prefs.getString("model", "Default") ?: "Default") }
    var mode by remember { mutableStateOf(prefs.getString("mode", "Fast") ?: "Fast") }
    var language by remember { mutableStateOf(prefs.getString("language", "English") ?: "English") }
    var username by remember { mutableStateOf(prefs.getString("username", "User") ?: "User") }
    var nickname by remember { mutableStateOf(prefs.getString("custom_nickname", "") ?: "") }
    var communicationStyle by remember { mutableStateOf(prefs.getString("communication_style", "Классический (ориентируется на ИИ)") ?: "Классический (ориентируется на ИИ)") }
    var customInstructions by remember { mutableStateOf(prefs.getString("custom_instructions", "") ?: "") }
    var avatarUri by remember { mutableStateOf(prefs.getString("avatar", null)) }
    var renameText by remember { mutableStateOf(username) }
    var attachments by remember { mutableStateOf(listOf<String>()) }
    var previewUri by remember { mutableStateOf<String?>(null) }
    var showAttach by remember { mutableStateOf(false) }
    var showModel by remember { mutableStateOf(false) }
    var showChatMenu by remember { mutableStateOf<String?>(null) }
    var renamingChatId by remember { mutableStateOf<String?>(null) }
    var chatRenameText by remember { mutableStateOf("") }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var confirmDeleteAccount by remember { mutableStateOf(false) }
    var showLogout by remember { mutableStateOf(false) }
    var selectedVersions by remember { mutableStateOf(mapOf<String, Int>()) }
    var notice by remember { mutableStateOf("") }
    var contextMessageIndex by remember { mutableStateOf<Int?>(null) }
    var selectingTextMessageIndex by remember { mutableStateOf<Int?>(null) }
    var editingMessageIndex by remember { mutableStateOf<Int?>(null) }
    var editMessageText by remember { mutableStateOf("") }

    val isRu = language == "Russian"
    fun tr(en: String, ru: String) = if (isRu) ru else en
    fun newChat() {
        currentId = null
        input = ""
        attachments = emptyList()
        drawer = false
        page = "chat"
    }
    fun updateMessage(chatId: String, index: Int, value: String) {
        val chat = chats.firstOrNull { it.id == chatId } ?: return
        val list = chat.messages.toMutableList()
        if (index in list.indices) list[index] = value
        saveChats(chats.map { if (it.id == chatId) chat.copy(messages = list) else it })
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        attachments = (attachments + uris.map { it.toString() }).distinct().take(10)
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && attachments.size < 10) attachments = attachments + uri.toString()
    }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                val bitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                if (bitmap != null) {
                    context.openFileOutput("profile_avatar.png", Context.MODE_PRIVATE).use { output ->
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)
                    }
                    val savedAvatar = Uri.fromFile(context.getFileStreamPath("profile_avatar.png")).toString()
                    avatarUri = savedAvatar
                    prefs.edit().putString("avatar", savedAvatar).apply()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        if (!prefs.getString("supabase_refresh_token", null).isNullOrBlank()) {
            val restored = withContext(Dispatchers.IO) { SupabaseAuth.refreshSession(context) }
            if (!restored && prefs.getString("supabase_refresh_token", null).isNullOrBlank()) {
                authUserEmail = ""
            } else if (restored) {
                cloudSyncMutex.lock()
                try {
                    val merged = withContext(Dispatchers.IO) { SupabaseChats.sync(context, chats) }
                    if (merged != null) writeLocalChats(merged)
                } finally {
                    cloudSyncMutex.unlock()
                }
            }
        }
    }

    BackHandler(drawer || page != "chat") {
        if (drawer) drawer = false else page = when (page) {
            "authEmail" -> "authWelcome"
            "authWelcome" -> "authWelcome"
            "rename", "language", "theme", "modelSettings", "providers", "customization" -> "settings"
            "account" -> "settings"
            else -> "chat"
        }
    }

    MaterialTheme(
        shapes = Shapes(
            extraSmall = RoundedCornerShape(24.dp),
            small = RoundedCornerShape(24.dp),
            medium = RoundedCornerShape(24.dp),
            large = RoundedCornerShape(24.dp),
            extraLarge = RoundedCornerShape(24.dp)
        ),
        colorScheme = darkColorScheme(
        primary = Color(0xFFE7E7E8),
        onPrimary = Color(0xFF202123),
        background = AppBg,
        surface = Surface1,
        onSurface = MainText
    )) {
        Box(Modifier.fillMaxSize().background(AppBg)) {
            Crossfade(targetState = page, animationSpec = tween(220), label = "page-transition") { targetPage ->
            when (targetPage) {
                "authWelcome" -> AuthWelcomePage(
                    onGoogle = {
                        if (!SupabaseAuth.startGoogleSignIn(context)) {
                            notice = tr("Could not start Google sign-in. Check your connection and try again.", "Не удалось запустить вход через Google. Проверь интернет и попробуй ещё раз.")
                        }
                    },
                    onEmail = { authIsLogin = false; authError = ""; page = "authEmail" },
                    onLogin = { authIsLogin = true; authError = ""; page = "authEmail" },
                    onSkip = {
                        prefs.edit().putBoolean("auth_intro_done", true).apply()
                        page = "chat"
                    },
                    tr = ::tr
                )
                "authEmail" -> AuthEmailPage(
                    tr = ::tr,
                    isLogin = authIsLogin,
                    email = authEmail,
                    onEmailChange = { authEmail = it; authError = "" },
                    password = authPassword,
                    onPasswordChange = { authPassword = it; authError = "" },
                    confirmPassword = authConfirmPassword,
                    onConfirmPasswordChange = { authConfirmPassword = it; authError = "" },
                    error = authError,
                    onBack = { page = "authWelcome" },
                    onSwitchMode = { authIsLogin = !authIsLogin; authError = "" },
                    loading = authLoading,
                    onSubmit = {
                        val validationError = when {
                            !android.util.Patterns.EMAIL_ADDRESS.matcher(authEmail.trim()).matches() -> tr("Enter a valid email address.", "Введите корректный адрес электронной почты.")
                            authPassword.length < 8 -> tr("Password must be at least 8 characters.", "Пароль должен содержать минимум 8 символов.")
                            !authIsLogin && authPassword != authConfirmPassword -> tr("Passwords do not match.", "Пароли не совпадают.")
                            else -> ""
                        }
                        if (validationError.isNotEmpty()) {
                            authError = validationError
                        } else if (!authLoading) {
                            authLoading = true
                            authError = ""
                            authScope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    if (authIsLogin) SupabaseAuth.signIn(context, authEmail.trim(), authPassword)
                                    else SupabaseAuth.signUp(context, authEmail.trim(), authPassword)
                                }
                                authLoading = false
                                authError = result.message
                                if (result.signedIn) {
                                    authUserEmail = result.email.ifBlank { authEmail.trim() }
                                    prefs.edit().putString("auth_email", authUserEmail).putBoolean("auth_intro_done", true).apply()
                                    authError = ""
                                    authPassword = ""
                                    authConfirmPassword = ""
                                    cloudSyncMutex.lock()
                                    try {
                                        val merged = withContext(Dispatchers.IO) { SupabaseChats.sync(context, chats) }
                                        if (merged != null) writeLocalChats(merged)
                                    } finally {
                                        cloudSyncMutex.unlock()
                                    }
                                    page = "chat"
                                }
                            }
                        }
                    }
                )
                "chat" -> {
                    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                        Row(
                            Modifier.fillMaxWidth().height(58.dp).padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RoundIconButton(Icons.Default.Menu, tr("Open menu", "Открыть меню")) { drawer = true }
                            Spacer(Modifier.width(8.dp))
                            Box {
                                Row(
                                    Modifier.clip(RoundedCornerShape(24.dp)).background(Surface1).clickable { showModel = true }.padding(horizontal = 14.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(model, color = MainText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                                    Spacer(Modifier.width(6.dp))
                                    Icon(if (showModel) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, null, tint = MutedText, modifier = Modifier.size(18.dp))
                                }
                                DropdownMenu(expanded = showModel, onDismissRequest = { showModel = false }, offset = DpOffset(0.dp, 8.dp), modifier = Modifier.clip(RoundedCornerShape(24.dp)).background(Surface2)) {
                                    listOf("Default", "DeepSeek", "Qwen", "DeepSeek (OpenRouter)", "Qwen (OpenRouter)", "ChatGPT", "Claude", "Gemini", "OpenRouter Auto").forEach { option ->
                                        DropdownMenuItem(leadingIcon = { Box(Modifier.size(8.dp).clip(CircleShape).background(if (model == option) MainText else MutedText.copy(alpha = .35f))) }, text = { Text(option, color = MainText) }, onClick = { model = option; prefs.edit().putString("model", option).apply(); showModel = false })
                                    }
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            RoundIconButton(Icons.Default.Add, tr("New chat", "Новый чат")) { newChat() }
                        }

                        val activeChat = chats.firstOrNull { it.id == currentId }
                        val messages = activeChat?.messages ?: emptyList()
                        if (messages.isEmpty()) {
                            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Hello", color = MainText, fontSize = 29.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        } else {
                            LazyColumn(
                                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)
                                    .pointerInput(selectingTextMessageIndex) {
                                        detectTapGestures {
                                            if (selectingTextMessageIndex != null) selectingTextMessageIndex = null
                                        }
                                    },
                                verticalArrangement = Arrangement.spacedBy(18.dp),
                                contentPadding = PaddingValues(top = 18.dp, bottom = 18.dp)
                            ) {
                                items(messages.size) { index ->
                                    val raw = messages[index]
                                    val isUser = raw.startsWith("U|")
                                    val versions = if (isUser) messageVersions(raw) else assistantMessageVersions(raw)
                                    val versionKey = (currentId ?: "new") + ":" + index
                                    val selectedVersion = (selectedVersions[versionKey] ?: (versions.size - 1)).coerceIn(0, versions.lastIndex)
                                    val body = if (isUser) versions[selectedVersion] + messageFiles(raw) else versions[selectedVersion]
                                    if (isUser) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                            Column(horizontalAlignment = Alignment.End) {
                                                Box {
                                                Box(
                                                    Modifier.widthIn(max = 310.dp)
                                                        .clip(RoundedCornerShape(24.dp))
                                                        .background(Surface2)
                                                        .then(
                                                            if (selectingTextMessageIndex == index) Modifier
                                                            else Modifier.combinedClickable(
                                                                onClick = { },
                                                                onLongClick = { contextMessageIndex = index }
                                                            )
                                                        )
                                                        .padding(horizontal = 16.dp, vertical = 12.dp)
                                                ) {
                                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        if (selectingTextMessageIndex == index) {
                                                            SelectionContainer {
                                                                Text(body.substringBefore("\n\n[Files:"), color = MainText, fontSize = 15.sp)
                                                            }
                                                        } else {
                                                            Text(body.substringBefore("\n\n[Files:"), color = MainText, fontSize = 15.sp)
                                                        }
                                                        val attachedUris = body.substringAfter("\n\n[Files:", "").substringBeforeLast("]").split("|").filter { it.startsWith("content://") }
                                                        attachedUris.forEach { AttachmentPreview(it) }
                                                    }
                                                }
                                                DropdownMenu(
                                                    expanded = contextMessageIndex == index,
                                                    onDismissRequest = { contextMessageIndex = null },
                                                    offset = DpOffset((-76).dp, 0.dp),
                                                    modifier = Modifier.width(196.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF303030))
                                                ) {
                                                    DropdownMenuItem(
                                                        leadingIcon = { Icon(Icons.Default.ContentCopy, null, tint = MainText) },
                                                        text = { Text("Copy", color = MainText) },
                                                        onClick = {
                                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                                            cm.setPrimaryClip(android.content.ClipData.newPlainText("message", body.substringBefore("\n\n[Files:")))
                                                            contextMessageIndex = null
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        leadingIcon = { Icon(Icons.Default.Edit, null, tint = MainText) },
                                                        text = { Text("Edit", color = MainText) },
                                                        onClick = {
                                                            editingMessageIndex = index
                                                            editMessageText = body.substringBefore("\n\n[Files:")
                                                            contextMessageIndex = null
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        leadingIcon = { Icon(Icons.Default.TextFields, null, tint = MainText) },
                                                        text = { Text("Select text", color = MainText) },
                                                        onClick = {
                                                            selectingTextMessageIndex = index
                                                            contextMessageIndex = null
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = Danger) },
                                                        text = { Text("Delete", color = Danger) },
                                                        onClick = {
                                                            val chat = chats.firstOrNull { it.id == currentId }
                                                            if (chat != null) saveChats(chats.map { if (it.id == chat.id) it.copy(messages = it.messages.filterIndexed { ix, _ -> ix != index }) else it })
                                                            contextMessageIndex = null
                                                        }
                                                    )
                                                }
                                                }
                                                if (versions.size > 1) {
                                                    Row(
                                                        Modifier.padding(top = 5.dp, end = 3.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                    ) {
                                                        Text("‹", color = if (selectedVersion > 0) MutedText else MutedText.copy(alpha = .28f), fontSize = 14.sp,
                                                            modifier = Modifier.clickable(enabled = selectedVersion > 0) {
                                                                selectedVersions = selectedVersions + (versionKey to (selectedVersion - 1))
                                                            }.padding(horizontal = 3.dp, vertical = 1.dp))
                                                        Text((selectedVersion + 1).toString() + "/" + versions.size, color = MutedText, fontSize = 10.sp, fontWeight = FontWeight.Normal)
                                                        Text("›", color = if (selectedVersion < versions.lastIndex) MutedText else MutedText.copy(alpha = .28f), fontSize = 14.sp,
                                                            modifier = Modifier.clickable(enabled = selectedVersion < versions.lastIndex) {
                                                                selectedVersions = selectedVersions + (versionKey to (selectedVersion + 1))
                                                            }.padding(horizontal = 3.dp, vertical = 1.dp))
                                                    }
                                                }
                                            }
                                        }
                                    } else if (body.isNotBlank()) {
                                        Column(Modifier.fillMaxWidth()) {
                                            Text("OverlayAI", color = MainText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                            Spacer(Modifier.height(7.dp))
                                            AnimatedAnswerText(body)
                                            val feedbackKey = (currentId ?: "new") + ":" + index
                                            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                                Icon(Icons.Default.ContentCopy, "Copy", tint = MutedText, modifier = Modifier.size(17.dp).clickable {
                                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                                    cm.setPrimaryClip(android.content.ClipData.newPlainText("message", body))
                                                    notice = tr("Copied", "Скопировано")
                                                })
                                                Spacer(Modifier.width(18.dp))
                                                Icon(Icons.Default.TextFields, "Select text", tint = MutedText, modifier = Modifier.size(18.dp).clickable { selectingTextMessageIndex = index })
                                                Spacer(Modifier.width(18.dp))
                                                Icon(Icons.Default.ThumbUpOffAlt, "Good response", tint = if (feedbackByMessage[feedbackKey] == 1) SendBlue else MainText, modifier = Modifier.size(19.dp).clickable { feedbackByMessage = feedbackByMessage + (feedbackKey to if (feedbackByMessage[feedbackKey] == 1) 0 else 1) })
                                                Spacer(Modifier.width(18.dp))
                                                Icon(Icons.Default.ThumbDownOffAlt, "Bad response", tint = if (feedbackByMessage[feedbackKey] == -1) SendBlue else MainText, modifier = Modifier.size(19.dp).clickable { feedbackByMessage = feedbackByMessage + (feedbackKey to if (feedbackByMessage[feedbackKey] == -1) 0 else -1) })
                                                Spacer(Modifier.width(18.dp))
                                                Box(Modifier.size(28.dp).clip(CircleShape).clickable {
                                                    if (!isSending) {
                                                        val chatId = currentId
                                                        val chat = chats.firstOrNull { it.id == chatId }
                                                        if (chat != null) {
                                                            isSending = true
                                                            val conversation = chat.messages.take(index).mapNotNull { item ->
                                                                when {
                                                                    item.startsWith("U|") -> "user" to messageVersions(item).lastOrNull().orEmpty()
                                                                    item.startsWith("A|") -> "assistant" to assistantMessageVersions(item).lastOrNull().orEmpty()
                                                                    else -> null
                                                                }
                                                            }
                                                            authScope.launch {
                                                                try {
                                                                    val next = withContext(Dispatchers.IO) { AIClient.reply(context, if (model == "Default") "DeepSeek" else model, mode, conversation) }
                                                                    val latest = chats.firstOrNull { it.id == chat.id } ?: chat
                                                                    if (index in latest.messages.indices && next.isNotBlank()) {
                                                                        val previous = assistantMessageVersions(latest.messages[index])
                                                                        val updated = latest.messages.toMutableList()
                                                                        updated[index] = encodeAssistantVersions(previous + next)
                                                                        saveChats(chats.map { if (it.id == chat.id) it.copy(messages = updated) else it })
                                                                        selectedVersions = selectedVersions + ((chat.id + ":" + index) to previous.size)
                                                                    }
                                                                } catch (error: Exception) {
                                                                    notice = error.message ?: tr("Regeneration failed.", "Не удалось перегенерировать ответ.")
                                                                } finally { isSending = false }
                                                            }
                                                        }
                                                    }
                                                }, contentAlignment = Alignment.Center) {
                                                    Icon(Icons.Default.Refresh, "Regenerate", tint = MainText, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                            if (versions.size > 1) {
                                                Row(Modifier.padding(top = 5.dp).clip(RoundedCornerShape(20.dp)).background(Surface1).padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                                                    Text("‹", color = if (selectedVersion > 0) MutedText else MutedText.copy(alpha = .3f), modifier = Modifier.clickable(enabled = selectedVersion > 0) { selectedVersions = selectedVersions + (versionKey to (selectedVersion - 1)) }.padding(horizontal = 5.dp), fontSize = 16.sp)
                                                    Text("${selectedVersion + 1}/${versions.size}", color = MutedText, fontSize = 10.sp)
                                                    Text("›", color = if (selectedVersion < versions.lastIndex) MutedText else MutedText.copy(alpha = .3f), modifier = Modifier.clickable(enabled = selectedVersion < versions.lastIndex) { selectedVersions = selectedVersions + (versionKey to (selectedVersion + 1)) }.padding(horizontal = 5.dp), fontSize = 16.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                                if (isSending) item { TypingIndicator() }
                            }
                        }

                        Column(Modifier.fillMaxWidth().imePadding().padding(horizontal = 10.dp, vertical = 8.dp)) {
                            if (attachments.isNotEmpty()) {
                                Row(
                                    Modifier.fillMaxWidth().padding(bottom = 8.dp).horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    attachments.forEachIndexed { i, uri ->
                                        AttachmentThumbnail(
                                            uriString = uri,
                                            onPreview = { previewUri = uri },
                                            onRemove = { attachments = attachments.filterIndexed { ix, _ -> ix != i } }
                                        )
                                    }
                                }
                            }
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Surface2).padding(horizontal = 5.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box {
                                    RoundIconButton(Icons.Default.Add, tr("Attach", "Прикрепить")) { showAttach = true }
                                    DropdownMenu(expanded = showAttach, onDismissRequest = { showAttach = false }, modifier = Modifier.width(210.dp).clip(RoundedCornerShape(24.dp)).background(Surface2)) {
                                        DropdownMenuItem(leadingIcon = { Icon(Icons.Default.PhotoLibrary, null, tint = MainText) }, text = { Text(tr("Gallery", "Галерея"), color = MainText) }, onClick = { showAttach = false; imagePicker.launch(arrayOf("image/*")) })
                                        DropdownMenuItem(leadingIcon = { Icon(Icons.Default.InsertDriveFile, null, tint = MainText) }, text = { Text(tr("File", "Файл"), color = MainText) }, onClick = { showAttach = false; filePicker.launch("*/*") })
                                        DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Videocam, null, tint = MainText) }, text = { Text(tr("Video", "Видео"), color = MainText) }, onClick = { showAttach = false; filePicker.launch("video/*") })
                                        HorizontalDivider(color = Surface3)
                                        DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Bolt, null, tint = MainText) }, text = { Text(tr("Fast", "Быстрый"), color = MainText) }, trailingIcon = { if (mode == "Fast") Box(Modifier.size(9.dp).clip(CircleShape).background(MainText)) }, onClick = { mode = "Fast"; prefs.edit().putString("mode", mode).apply(); showAttach = false })
                                        DropdownMenuItem(leadingIcon = { Icon(Icons.Default.Psychology, null, tint = MainText) }, text = { Text(tr("Thinking", "Рассуждение"), color = MainText) }, trailingIcon = { if (mode == "Thinking") Box(Modifier.size(9.dp).clip(CircleShape).background(MainText)) }, onClick = { mode = "Thinking"; prefs.edit().putString("mode", mode).apply(); showAttach = false })
                                    }
                                }
                                BasicTextField(
                                    value = input,
                                    onValueChange = { input = it },
                                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 11.dp),
                                    textStyle = androidx.compose.ui.text.TextStyle(color = MainText, fontSize = 15.sp),
                                    cursorBrush = androidx.compose.ui.graphics.SolidColor(MainText),
                                    decorationBox = { inner ->
                                        Box {
                                            if (input.isEmpty()) Text(tr("Чем могу помочь?", "Чем могу помочь?"), color = MutedText, fontSize = 15.sp)
                                            inner()
                                        }
                                    }
                                )
                                RoundIconButton(Icons.Default.ArrowUpward, tr("Send", "Отправить"), filled = true) {
                                    if (!isSending && (input.isNotBlank() || attachments.isNotEmpty())) {
                                        val id = currentId ?: UUID.randomUUID().toString()
                                        val fileText = if (attachments.isEmpty()) "" else "\n\n[Files:" + attachments.joinToString("|") + "]"
                                        val userMessage = "U|" + input.trim() + fileText
                                        val old = chats.firstOrNull { it.id == id }
                                        val updated = (old ?: ChatItem(id, emptyList())).copy(messages = (old?.messages ?: emptyList()) + userMessage)
                                        saveChats(listOf(updated) + chats.filterNot { it.id == id })
                                        currentId = id
                                        input = ""
                                        attachments = emptyList()
                                        isSending = true
                                        val provider = if (model == "Default") "DeepSeek" else model
                                        val conversation = updated.messages.mapNotNull { raw ->
                                            when {
                                                raw.startsWith("U|") -> "user" to messageVersions(raw).lastOrNull().orEmpty()
                                                raw.startsWith("A|") -> "assistant" to raw.removePrefix("A|")
                                                else -> null
                                            }
                                        }
                                        authScope.launch {
                                            try {
                                                val answer = withContext(Dispatchers.IO) {
                                                    AIClient.reply(context, provider, mode, conversation)
                                                }
                                                val latest = chats.firstOrNull { it.id == id } ?: updated
                                                val withAnswer = if (answer.isBlank()) latest else latest.copy(messages = latest.messages + encodeAssistantVersions(listOf(answer)))
                                                saveChats(listOf(withAnswer) + chats.filterNot { it.id == id })
                                            } catch (error: Exception) {
                                                notice = error.message ?: tr("AI request failed.", "Не удалось получить ответ от ИИ.")
                                            } finally {
                                                isSending = false
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                "settings" -> SettingsPage(
                    tr = ::tr,
                    username = username,
                    avatarUri = avatarUri,
                    language = if (isRu) "Russian" else "English",
                    onBack = { page = "chat" },
                    onAccount = { page = "account" },
                    onLanguage = { page = "language" },
                    onTheme = { page = "theme" },
                    onModel = { page = "modelSettings" },
                    onProviders = { page = "providers" },
                    onCustomization = { page = "customization" },
                    onLogout = { showLogout = true },
                    onDeleteAll = { confirmDeleteAll = true },
                    onDeleteAccount = { confirmDeleteAccount = true }
                )
                "account" -> AccountPage(
                    tr = ::tr,
                    username = username,
                    email = authUserEmail,
                    avatarUri = avatarUri,
                    onBack = { page = "settings" },
                    onAvatar = { avatarPicker.launch(arrayOf("image/*")) },
                    onRename = { renameText = username; page = "rename" }
                )
                "rename" -> SimplePage(tr("Username", "Имя пользователя"), { page = "account" }) {
                    OutlinedTextField(value = renameText, onValueChange = { renameText = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text(tr("Username", "Имя пользователя")) })
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(tr("Save", "Сохранить")) {
                        username = renameText.trim().ifBlank { "User" }
                        prefs.edit().putString("username", username).apply()
                        page = "account"
                    }
                }
                "language" -> SimplePage(tr("Language", "Язык"), { page = "settings" }) {
                    listOf("English", "Russian").forEach { option ->
                        SelectRow(option, if (language == option) "✓" else "") {
                            language = option
                            prefs.edit().putString("language", option).apply()
                        }
                    }
                }
                "theme" -> SimplePage(tr("Theme", "Тема"), { page = "settings" }) {
                    SelectRow("Dark", "✓") {}
                }
                "modelSettings" -> SimplePage(tr("Model", "Модель"), { page = "settings" }) {
                    Text(tr("Choose the model used in the chat.", "Выбери модель, которая будет использоваться в чате."), color = MutedText, fontSize = 13.sp)
                    listOf("Default", "DeepSeek", "Qwen", "DeepSeek (OpenRouter)", "Qwen (OpenRouter)", "ChatGPT", "Claude", "Gemini", "OpenRouter Auto").forEach { option ->
                        SelectRow(option, if (model == option) "●" else "") {
                            model = option
                            prefs.edit().putString("model", option).apply()
                        }
                    }
                }
                "providers" -> ProviderSettingsPage(context = context, tr = ::tr, onBack = { page = "settings" })
                "customization" -> CustomizationPage(
                    tr = ::tr,
                    nickname = nickname,
                    onNicknameChange = { nickname = it; prefs.edit().putString("custom_nickname", it).apply() },
                    communicationStyle = communicationStyle,
                    onStyleChange = { communicationStyle = it; prefs.edit().putString("communication_style", it).apply() },
                    instructions = customInstructions,
                    onInstructionsChange = { customInstructions = it; prefs.edit().putString("custom_instructions", it).apply() },
                    onBack = { page = "settings" }
                )
            }
            }

            if (editingMessageIndex != null) {
                Dialog(onDismissRequest = { editingMessageIndex = null }) {
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(26.dp))
                            .background(Color(0xFF202020))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Text(tr("Edit message", "Изменить сообщение"), color = MainText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(
                            value = editMessageText,
                            onValueChange = { editMessageText = it },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                            label = { Text(tr("Message", "Сообщение")) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = MainText,
                                unfocusedTextColor = MainText,
                                focusedBorderColor = MutedText,
                                unfocusedBorderColor = Surface3,
                                focusedLabelColor = MutedText,
                                unfocusedLabelColor = MutedText,
                                cursorColor = MainText
                            )
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { editingMessageIndex = null }) {
                                Text(tr("Cancel", "Отмена"), color = MutedText)
                            }
                            Spacer(Modifier.width(8.dp))
                            PrimaryButton(tr("Save", "Сохранить")) {
                                val chat = chats.firstOrNull { it.id == currentId }
                                val ix = editingMessageIndex
                                if (chat != null && ix != null && ix in chat.messages.indices) {
                                    val original = chat.messages[ix]
                                    val previousVersions = messageVersions(original)
                                    val nextText = editMessageText.trim()
                                    if (nextText.isNotBlank() && nextText != previousVersions.last()) {
                                        val nextVersions = previousVersions + nextText
                                        val updatedMessage = encodeMessageVersions(nextVersions, messageFiles(original))
                                        saveChats(chats.map { if (it.id == chat.id) it.copy(messages = it.messages.toMutableList().also { list -> list[ix] = updatedMessage }) else it })
                                        selectedVersions = selectedVersions + ((chat.id + ":" + ix) to nextVersions.lastIndex)
                                    }
                                }
                                editingMessageIndex = null
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = drawer, enter = fadeIn(tween(180)), exit = fadeOut(tween(180))) {
                Row(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .58f))) {
                    Column(
                        Modifier.fillMaxHeight().fillMaxWidth(.86f).animateEnterExit(enter = slideInHorizontally(initialOffsetX = { -it }, animationSpec = tween(240)), exit = slideOutHorizontally(targetOffsetX = { -it }, animationSpec = tween(200))).clip(RoundedCornerShape(topEnd = 28.dp, bottomEnd = 28.dp)).background(DrawerBg).statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).clickable { page = "account"; drawer = false }.padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AvatarView(avatarUri, username, 40.dp)
                                Spacer(Modifier.width(12.dp))
                                Text(username, color = MainText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Icon(Icons.Default.ChevronRight, tr("Open settings", "Открыть настройки"), tint = MutedText, modifier = Modifier.size(22.dp).clip(CircleShape).clickable { page = "settings"; drawer = false }.padding(2.dp))
                        }
                        Spacer(Modifier.height(15.dp))
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color(0xFF303030)).padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Search, null, tint = Color(0xFFD6D6D6), modifier = Modifier.size(19.dp))
                            BasicTextField(search, { search = it }, Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 13.dp), textStyle = androidx.compose.ui.text.TextStyle(color = MainText, fontSize = 14.sp), decorationBox = { inner ->
                                Box { if (search.isEmpty()) Text("Search", color = Color(0xFFD6D6D6)); inner() }
                            })
                        }
                        Spacer(Modifier.height(14.dp))
                        val now = java.time.LocalDate.now()
                        val visibleChats = chats.filter { chat ->
                            val title = chat.title.ifBlank { chat.messages.firstOrNull()?.removePrefix("U|")?.substringBefore("\n") ?: tr("New chat", "Новый чат") }
                            search.isBlank() || title.contains(search, true)
                        }
                        val pinnedChats = visibleChats.filter { it.pinned }.sortedByDescending { it.createdAt }
                        val unpinnedChats = visibleChats.filterNot { it.pinned }
                        val groups = listOf(
                            tr("Today", "Сегодня") to unpinnedChats.filter { java.time.Instant.ofEpochMilli(it.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate() == now },
                            tr("Yesterday", "Вчера") to unpinnedChats.filter { java.time.Instant.ofEpochMilli(it.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate() == now.minusDays(1) },
                            tr("7 days", "7 дней") to unpinnedChats.filter { val d = java.time.Instant.ofEpochMilli(it.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate(); d < now.minusDays(1) && d >= now.minusDays(7) },
                            tr("Month", "Месяц") to unpinnedChats.filter { val d = java.time.Instant.ofEpochMilli(it.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate(); d < now.minusDays(7) && d >= now.minusDays(30) },
                            tr("Older", "Ранее") to unpinnedChats.filter { java.time.Instant.ofEpochMilli(it.createdAt).atZone(java.time.ZoneId.systemDefault()).toLocalDate() < now.minusDays(30) }
                        )
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (pinnedChats.isNotEmpty()) {
                                item { Text("Pin", color = MutedText, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 9.dp, top = 7.dp, bottom = 4.dp)) }
                                items(pinnedChats, key = { it.id }) { chat -> ChatDrawerRow(chat, currentId == chat.id, showChatMenu == chat.id, tr("New chat", "Новый чат"), { currentId = chat.id; drawer = false }, { showChatMenu = chat.id }, { saveChats(chats.map { if (it.id == chat.id) it.copy(pinned = !it.pinned) else it }); showChatMenu = null }, { chatRenameText = chat.title.ifBlank { chat.messages.firstOrNull()?.removePrefix("U|")?.substringBefore("\\n") ?: "" }; renamingChatId = chat.id; showChatMenu = null }, { saveChats(chats.filterNot { it.id == chat.id }); if (currentId == chat.id) currentId = null; showChatMenu = null }, { showChatMenu = null }, ::tr) }
                            }
                            groups.forEach { (label, itemsInGroup) ->
                                if (itemsInGroup.isNotEmpty()) {
                                    item { Text(label, color = MutedText.copy(alpha = .78f), fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 9.dp, top = 12.dp, bottom = 4.dp)) }
                                    items(itemsInGroup, key = { it.id }) { chat ->
                                        ChatDrawerRow(chat, currentId == chat.id, showChatMenu == chat.id, tr("New chat", "Новый чат"), { currentId = chat.id; drawer = false }, { showChatMenu = chat.id }, { saveChats(chats.map { if (it.id == chat.id) it.copy(pinned = !it.pinned) else it }); showChatMenu = null }, { chatRenameText = chat.title.ifBlank { chat.messages.firstOrNull()?.removePrefix("U|")?.substringBefore("\\n") ?: "" }; renamingChatId = chat.id; showChatMenu = null }, { saveChats(chats.filterNot { it.id == chat.id }); if (currentId == chat.id) currentId = null; showChatMenu = null }, { showChatMenu = null }, ::tr)
                                    }
                                }
                            }
                        }

                    }
                    Box(Modifier.fillMaxSize().clickable { drawer = false })
                }
            }

            if (renamingChatId != null) {
                val target = chats.firstOrNull { it.id == renamingChatId }
                Dialog(onDismissRequest = { renamingChatId = null }) {
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Surface2).padding(20.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                        Text(tr("Rename chat", "Переименовать чат"), color = MainText, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.CenterHorizontally))
                        OutlinedTextField(
                            value = chatRenameText, onValueChange = { chatRenameText = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = MainText, unfocusedTextColor = MainText, focusedBorderColor = MutedText, unfocusedBorderColor = Surface3, cursorColor = MainText)
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { renamingChatId = null }) { Text(tr("Cancel", "Отмена"), color = MutedText) }
                            Spacer(Modifier.width(8.dp))
                            Button(onClick = {
                                if (target != null) saveChats(chats.map { if (it.id == target.id) it.copy(title = chatRenameText.trim()) else it })
                                renamingChatId = null
                            }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE7E7E8), contentColor = Color(0xFF202020)), shape = RoundedCornerShape(50)) {
                                Text(tr("Save", "Сохранить"), fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
            if (confirmDeleteAll) {
                AlertDialog(
                    onDismissRequest = { confirmDeleteAll = false },
                    title = { Text(tr("Delete all chats?", "Удалить все чаты?")) },
                    text = { Text(tr("This will remove all conversations saved on this device.", "Все диалоги, сохранённые на этом устройстве, будут удалены.")) },
                    confirmButton = { TextButton(onClick = { saveChats(emptyList()); currentId = null; confirmDeleteAll = false; page = "settings" }) { Text(tr("Delete", "Удалить"), color = Danger) } },
                    dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text(tr("Cancel", "Отмена")) } },
                    containerColor = Surface2
                )
            }
            if (confirmDeleteAccount) {
                AlertDialog(
                    onDismissRequest = { confirmDeleteAccount = false },
                    title = { Text(tr("Delete account", "Удалить аккаунт")) },
                    text = { Text(tr("There is no online account in this preview, so there is nothing to delete.", "В этой версии нет онлайн-аккаунта, поэтому удалять нечего.")) },
                    confirmButton = { TextButton(onClick = { confirmDeleteAccount = false }) { Text("OK") } },
                    containerColor = Surface2
                )
            }
            if (showLogout) {
                AlertDialog(
                    onDismissRequest = { showLogout = false },
                    title = { Text(tr("Log out", "Выйти")) },
                    text = { Text(tr("Sign-in is not enabled in this preview.", "Вход в аккаунт пока не подключён.")) },
                    confirmButton = { TextButton(onClick = {
                        SupabaseAuth.signOut(context)
                        authUserEmail = ""
                        prefs.edit().remove("auth_email").putBoolean("auth_intro_done", false).apply()
                        authPassword = ""
                        authConfirmPassword = ""
                        showLogout = false
                        page = "authWelcome"
                    }) { Text(tr("Log out", "Выйти")) } },
                    containerColor = Surface2
                )
            }
            if (previewUri != null) {
                val contextForPreview = LocalContext.current
                val previewBitmap = remember(previewUri) {
                    runCatching {
                        contextForPreview.contentResolver.openInputStream(Uri.parse(previewUri!!))?.use { BitmapFactory.decodeStream(it) }
                    }.getOrNull()
                }
                Dialog(onDismissRequest = { previewUri = null }) {
                    Box(
                        Modifier.fillMaxWidth().height(440.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF171717)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (previewBitmap != null) {
                            Image(
                                previewBitmap.asImageBitmap(),
                                contentDescription = "Image preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxWidth().padding(14.dp).height(400.dp)
                            )
                        } else {
                            Text(tr("Preview unavailable", "Предпросмотр недоступен"), color = MutedText)
                        }
                        IconButton(
                            onClick = { previewUri = null },
                            modifier = Modifier.align(Alignment.TopEnd).padding(7.dp).size(30.dp).clip(CircleShape).background(Surface3)
                        ) {
                            Icon(Icons.Default.Close, tr("Close preview", "Закрыть предпросмотр"), tint = MainText, modifier = Modifier.size(17.dp))
                        }
                    }
                }
            }

            if (notice.isNotEmpty()) {
                Row(
                    Modifier.align(Alignment.BottomCenter)
                        .padding(horizontal = 16.dp, vertical = 90.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Surface3)
                        .clickable { notice = "" }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(notice, color = MainText, modifier = Modifier.weight(1f), fontSize = 12.sp)
                    Spacer(Modifier.width(10.dp))
                    Icon(Icons.Default.Close, "Закрыть", tint = MutedText, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
 
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatDrawerRow(
    chat: ChatItem,
    selected: Boolean,
    menuExpanded: Boolean,
    fallbackTitle: String,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onPin: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    tr: (String, String) -> String
) {
    val title = chat.title.ifBlank { chat.messages.firstOrNull()?.removePrefix("U|")?.substringBefore("\\n")?.ifBlank { fallbackTitle } ?: fallbackTitle }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(if (selected) Color(0xFF242424) else Color.Transparent)
            .combinedClickable(onClick = onOpen, onLongClick = onLongPress)
            .padding(start = 12.dp, end = 7.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (chat.pinned) Icon(Icons.Default.PushPin, null, tint = MutedText, modifier = Modifier.size(15.dp))
        Text(title, color = MainText, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = if (chat.pinned) 7.dp else 0.dp))
        DropdownMenu(expanded = menuExpanded, onDismissRequest = onDismiss, modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(Color(0xFF242424))) {
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Default.PushPin, null, tint = MainText) },
                text = { Text(if (chat.pinned) "Unpin" else "Pin", color = MainText) },
                onClick = onPin
            )
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Default.Edit, null, tint = MainText) },
                text = { Text(tr("Rename", "Переименовать"), color = MainText) },
                onClick = onRename
            )
            DropdownMenuItem(
                leadingIcon = { Icon(Icons.Default.DeleteOutline, null, tint = Danger) },
                text = { Text(tr("Delete", "Удалить"), color = Danger) },
                onClick = onDelete
            )
        }
    }
}

@Composable
private fun RoundIconButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, filled: Boolean = false, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(42.dp).clip(CircleShape).background(if (filled) SendBlue else Color.Transparent)) {
        Icon(icon, description, tint = MainText, modifier = Modifier.size(21.dp))
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(24.dp)).background(if (selected) Surface3 else Color.Transparent).clickable { onClick() }.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (label == "Thinking") Icons.Default.Psychology else Icons.Default.Bolt, null, tint = if (selected) MainText else MutedText, modifier = Modifier.size(14.dp))
        Text(label, color = if (selected) MainText else MutedText, fontSize = 12.sp, modifier = Modifier.padding(start = if (label == "Thinking") 5.dp else 0.dp))
    }
}

@Composable
private fun SettingsPage(
    tr: (String, String) -> String,
    username: String,
    avatarUri: String?,
    language: String,
    onBack: () -> Unit,
    onAccount: () -> Unit,
    onLanguage: () -> Unit,
    onTheme: () -> Unit,
    onModel: () -> Unit,
    onProviders: () -> Unit,
    onCustomization: () -> Unit,
    onLogout: () -> Unit,
    onDeleteAll: () -> Unit,
    onDeleteAccount: () -> Unit
) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
        PageHeader(tr("Settings", "Настройки"), onBack)
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Surface1).clickable { onAccount() }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            AvatarView(avatarUri, username, 46.dp)
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(username, color = MainText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Text(tr("Account", "Аккаунт"), color = MutedText, fontSize = 12.sp)
            }
            Icon(Icons.Default.ChevronRight, null, tint = MutedText)
        }
        Spacer(Modifier.height(28.dp))
        Text(tr("App", "Приложение"), color = MutedText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Surface1).padding(horizontal = 14.dp)) {
            SettingsRow(Icons.Default.Language, tr("Language", "Язык"), language, onLanguage)
            HorizontalDivider(color = Surface3.copy(alpha = .5f))
            SettingsRow(Icons.Default.WbSunny, tr("Theme", "Тема"), "Dark", onTheme)
            HorizontalDivider(color = Surface3.copy(alpha = .5f))
            SettingsRow(Icons.Default.Menu, tr("Model", "Модель"), "›", onModel)
            HorizontalDivider(color = Surface3.copy(alpha = .5f))
            SettingsRow(Icons.Default.Key, tr("Providers", "Провайдеры"), "›", onProviders)
            HorizontalDivider(color = Surface3.copy(alpha = .5f))
            SettingsRow(Icons.Default.Palette, tr("Customization", "Кастомизация"), "›", onCustomization)
        }
        Spacer(Modifier.height(18.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Surface1).padding(horizontal = 14.dp)) {
            SettingsRow(Icons.Default.Logout, tr("Log out", "Выйти"), "", onLogout)
            HorizontalDivider(color = Surface3.copy(alpha = .5f))
            SettingsRow(Icons.Default.DeleteOutline, tr("Delete all chats", "Удалить все чаты"), "", onDeleteAll, danger = true)
            HorizontalDivider(color = Surface3.copy(alpha = .5f))
            SettingsRow(Icons.Default.DeleteForever, tr("Delete account", "Удалить аккаунт"), "", onDeleteAccount, danger = true)
        }
    }
}


@Composable
private fun ProviderSettingsPage(context: Context, tr: (String, String) -> String, onBack: () -> Unit) {
    var deepSeekKey by remember { mutableStateOf("") }
    var qwenKey by remember { mutableStateOf("") }
    var openRouterKey by remember { mutableStateOf("") }
    var chatGptKey by remember { mutableStateOf("") }
    var claudeKey by remember { mutableStateOf("") }
    var geminiKey by remember { mutableStateOf("") }
    var deepSeekSaved by remember { mutableStateOf(ProviderKeys.has(context, "DeepSeek")) }
    var qwenSaved by remember { mutableStateOf(ProviderKeys.has(context, "Qwen")) }
    var openRouterSaved by remember { mutableStateOf(ProviderKeys.has(context, "OpenRouter")) }
    var chatGptSaved by remember { mutableStateOf(ProviderKeys.has(context, "ChatGPT")) }
    var claudeSaved by remember { mutableStateOf(ProviderKeys.has(context, "Claude")) }
    var geminiSaved by remember { mutableStateOf(ProviderKeys.has(context, "Gemini")) }
    var restoreCode by remember { mutableStateOf("") }
    var recoveryCode by remember { mutableStateOf<String?>(null) }
    var vaultStatus by remember { mutableStateOf("") }
    var vaultBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun syncBackup() {
        if (ProviderKeys.getRecoveryCode(context).isNullOrBlank()) return
        scope.launch {
            try {
                val synced = withContext(Dispatchers.IO) { SupabaseKeyVault.syncExisting(context) }
                if (synced) vaultStatus = tr("Encrypted cloud backup updated.", "Зашифрованная облачная копия обновлена.")
            } catch (e: Exception) {
                vaultStatus = e.message ?: tr("Cloud backup update failed.", "Не удалось обновить облачную копию.")
            }
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(17.dp)
    ) {
        PageHeader(tr("Providers", "Провайдеры"), onBack)
        Text(tr("Add API keys to let OverlayAI send messages to an AI model. Keys are encrypted on this device.", "Добавь API-ключи, чтобы OverlayAI мог отправлять сообщения ИИ. Ключи шифруются на этом устройстве."), color = MutedText, fontSize = 13.sp)

        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Surface1).padding(15.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Text(tr("Cloud backup", "Облачная копия"), color = MainText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(
                tr("Create a recovery code to restore your provider keys after reinstalling OverlayAI. The keys are encrypted on your device before upload. Supabase stores only encrypted data.",
                    "Создай код восстановления, чтобы вернуть API-ключи после переустановки OverlayAI. Ключи шифруются на устройстве до отправки. В Supabase хранится только зашифрованная копия."),
                color = MutedText, fontSize = 12.sp
            )
            Button(
                onClick = {
                    if (!vaultBusy) scope.launch {
                        vaultBusy = true
                        vaultStatus = tr("Creating encrypted backup…", "Создаю зашифрованную копию…")
                        try {
                            val code = withContext(Dispatchers.IO) { SupabaseKeyVault.createBackup(context) }
                            recoveryCode = code
                            vaultStatus = tr("Backup created. Save the recovery code somewhere safe.", "Копия создана. Сохрани код восстановления в надёжном месте.")
                        } catch (e: Exception) {
                            vaultStatus = e.message ?: tr("Could not create backup.", "Не удалось создать копию.")
                        } finally {
                            vaultBusy = false
                        }
                    }
                },
                enabled = !vaultBusy,
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE7E7E8), contentColor = AppBg)
            ) {
                Text(if (vaultBusy) tr("Please wait…", "Подожди…") else tr("Create recovery code", "Создать код восстановления"))
            }
            Text(tr("After reinstalling, sign in to the same OverlayAI account and enter your code below. If you lose the code, the encrypted backup cannot be opened. Creating a new code replaces the previous cloud backup.",
                "После переустановки войди в тот же аккаунт OverlayAI и введи код ниже. Если потеряешь код, открыть зашифрованную копию не получится. Создание нового кода заменяет предыдущую облачную копию."),
                color = MutedText, fontSize = 11.sp
            )
            OutlinedTextField(
                value = restoreCode,
                onValueChange = { restoreCode = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text(tr("Recovery code", "Код восстановления")) },
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = MainText, unfocusedTextColor = MainText,
                    focusedBorderColor = Surface3, unfocusedBorderColor = Surface3,
                    focusedContainerColor = Surface2, unfocusedContainerColor = Surface2,
                    focusedLabelColor = MutedText, unfocusedLabelColor = MutedText, cursorColor = MainText
                )
            )
            Button(
                onClick = {
                    if (!vaultBusy) scope.launch {
                        vaultBusy = true
                        vaultStatus = tr("Restoring keys…", "Восстанавливаю ключи…")
                        try {
                            val count = withContext(Dispatchers.IO) { SupabaseKeyVault.restore(context, restoreCode.trim()) }
                            deepSeekSaved = ProviderKeys.has(context, "DeepSeek")
                            qwenSaved = ProviderKeys.has(context, "Qwen")
                            openRouterSaved = ProviderKeys.has(context, "OpenRouter")
                            chatGptSaved = ProviderKeys.has(context, "ChatGPT")
                            claudeSaved = ProviderKeys.has(context, "Claude")
                            geminiSaved = ProviderKeys.has(context, "Gemini")
                            restoreCode = ""
                            vaultStatus = tr("$count provider key(s) restored.", "Восстановлено ключей: $count.")
                        } catch (e: Exception) {
                            vaultStatus = e.message ?: tr("Could not restore keys.", "Не удалось восстановить ключи.")
                        } finally {
                            vaultBusy = false
                        }
                    }
                },
                enabled = !vaultBusy && restoreCode.isNotBlank(),
                shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Surface3, contentColor = MainText)
            ) {
                Text(tr("Restore keys", "Восстановить ключи"))
            }
            if (vaultStatus.isNotBlank()) Text(vaultStatus, color = MutedText, fontSize = 12.sp)
        }

        ProviderKeyCard("DeepSeek", deepSeekKey, { deepSeekKey = it }, deepSeekSaved, {
            ProviderKeys.save(context, "DeepSeek", deepSeekKey)
            deepSeekKey = ""
            deepSeekSaved = ProviderKeys.has(context, "DeepSeek")
            syncBackup()
        }, {
            ProviderKeys.remove(context, "DeepSeek")
            deepSeekSaved = false
            deepSeekKey = ""
            syncBackup()
        }, tr)
        ProviderKeyCard("Qwen", qwenKey, { qwenKey = it }, qwenSaved, {
            ProviderKeys.save(context, "Qwen", qwenKey)
            qwenKey = ""
            qwenSaved = ProviderKeys.has(context, "Qwen")
            syncBackup()
        }, {
            ProviderKeys.remove(context, "Qwen")
            qwenSaved = false
            qwenKey = ""
            syncBackup()
        }, tr)
        ProviderKeyCard("OpenRouter", openRouterKey, { openRouterKey = it }, openRouterSaved, {
            ProviderKeys.save(context, "OpenRouter", openRouterKey)
            openRouterKey = ""
            openRouterSaved = ProviderKeys.has(context, "OpenRouter")
            syncBackup()
        }, {
            ProviderKeys.remove(context, "OpenRouter")
            openRouterSaved = false
            openRouterKey = ""
            syncBackup()
        }, tr)
        ProviderKeyCard("ChatGPT · OpenAI", chatGptKey, { chatGptKey = it }, chatGptSaved, {
            ProviderKeys.save(context, "ChatGPT", chatGptKey)
            chatGptKey = ""
            chatGptSaved = ProviderKeys.has(context, "ChatGPT")
            syncBackup()
        }, {
            ProviderKeys.remove(context, "ChatGPT")
            chatGptSaved = false
            chatGptKey = ""
            syncBackup()
        }, tr)
        ProviderKeyCard("Claude · Anthropic", claudeKey, { claudeKey = it }, claudeSaved, {
            ProviderKeys.save(context, "Claude", claudeKey)
            claudeKey = ""
            claudeSaved = ProviderKeys.has(context, "Claude")
            syncBackup()
        }, {
            ProviderKeys.remove(context, "Claude")
            claudeSaved = false
            claudeKey = ""
            syncBackup()
        }, tr)
        ProviderKeyCard("Gemini · Google", geminiKey, { geminiKey = it }, geminiSaved, {
            ProviderKeys.save(context, "Gemini", geminiKey)
            geminiKey = ""
            geminiSaved = ProviderKeys.has(context, "Gemini")
            syncBackup()
        }, {
            ProviderKeys.remove(context, "Gemini")
            geminiSaved = false
            geminiKey = ""
            syncBackup()
        }, tr)
        Text(tr("OpenRouter gives access to models from several AI companies through one key. Model prices and availability differ; check them before use.", "OpenRouter даёт доступ к моделям разных компаний через один ключ. Цены и доступность моделей различаются — проверь их перед использованием."), color = MutedText, fontSize = 12.sp)
        Text(tr("API usage may cost money depending on your provider account and plan. Never share your keys or recovery code.", "Использование API может быть платным — это зависит от аккаунта и тарифа провайдера. Никому не отправляй API-ключи или код восстановления."), color = MutedText, fontSize = 12.sp)
    }

    if (recoveryCode != null) {
        Dialog(onDismissRequest = { recoveryCode = null }) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Color(0xFF202020)).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp)
            ) {
                Text(tr("Your recovery code", "Твой код восстановления"), color = MainText, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(tr("Copy it and keep it somewhere private. It will not be shown again in this window.", "Скопируй его и сохрани в личном месте. В этом окне он больше не появится."), color = MutedText, fontSize = 13.sp)
                SelectionContainer {
                    Text(recoveryCode.orEmpty(), color = MainText, fontSize = 14.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("OverlayAI recovery code", recoveryCode.orEmpty()))
                        vaultStatus = tr("Recovery code copied.", "Код восстановления скопирован.")
                    }) {
                        Text(tr("Copy code", "Скопировать код"), color = MainText)
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { recoveryCode = null }) {
                        Text(tr("Saved", "Сохранил"), color = MainText)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderKeyCard(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
    saved: Boolean,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    tr: (String, String) -> String
) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Surface1).padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = MainText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(if (saved) tr("Key saved", "Ключ сохранён") else tr("Not connected", "Не подключён"), color = if (saved) Color(0xFF91C99A) else MutedText, fontSize = 12.sp)
        }
        OutlinedTextField(
            value = value, onValueChange = onValueChange, modifier = Modifier.fillMaxWidth(),
            singleLine = true, label = { Text(tr("API key", "API-ключ")) },
            visualTransformation = PasswordVisualTransformation(), shape = RoundedCornerShape(18.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = MainText, unfocusedTextColor = MainText,
                focusedBorderColor = Surface3, unfocusedBorderColor = Surface3,
                focusedContainerColor = Surface2, unfocusedContainerColor = Surface2,
                focusedLabelColor = MutedText, unfocusedLabelColor = MutedText, cursorColor = MainText
            )
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onSave, enabled = value.isNotBlank(), shape = RoundedCornerShape(22.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE7E7E8), contentColor = AppBg)) {
                Text(tr("Save key", "Сохранить ключ"))
            }
            if (saved) TextButton(onClick = onDelete) { Text(tr("Remove", "Удалить"), color = Danger) }
        }
    }
}

@Composable
private fun CustomizationPage(
    tr: (String, String) -> String,
    nickname: String,
    onNicknameChange: (String) -> Unit,
    communicationStyle: String,
    onStyleChange: (String) -> Unit,
    instructions: String,
    onInstructionsChange: (String) -> Unit,
    onBack: () -> Unit
) {
    val styles = listOf(
        "Классический (ориентируется на ИИ)",
        "Коротко и по делу",
        "Много воды",
        "Профессионал"
    )
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 20.dp)
    ) {
        PageHeader(tr("Customization", "Кастомизация"), onBack)
        Column(
            Modifier.fillMaxSize().padding(bottom = 12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(22.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(tr("Nickname", "Псевдоним"), color = MainText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(tr("How would you like Overlay AI to address you?", "Как вы хотите, чтобы Overlay AI вас называл?"), color = MutedText, fontSize = 13.sp)
                OutlinedTextField(
                    value = nickname,
                    onValueChange = onNicknameChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text(tr("Enter a nickname", "Введите псевдоним"), color = MutedText) },
                    shape = RoundedCornerShape(20.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MainText,
                        unfocusedTextColor = MainText,
                        focusedBorderColor = Surface3,
                        unfocusedBorderColor = Surface3,
                        focusedContainerColor = Surface1,
                        unfocusedContainerColor = Surface1,
                        cursorColor = MainText
                    )
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(tr("Communication style", "Стиль общения"), color = MainText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(tr("How would you like Overlay AI to communicate?", "Как вы хотите, чтобы Overlay AI общался?"), color = MutedText, fontSize = 13.sp)
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                        .background(Surface1).padding(horizontal = 14.dp)
                ) {
                    styles.forEachIndexed { index, style ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                .clickable { onStyleChange(style) }
                                .padding(vertical = 14.dp, horizontal = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                when (style) {
                                    "Классический (ориентируется на ИИ)" -> tr("Classic (AI-guided)", style)
                                    "Коротко и по делу" -> tr("Concise and to the point", style)
                                    "Много воды" -> tr("Detailed and elaborate", style)
                                    else -> tr("Professional", style)
                                },
                                color = MainText,
                                fontSize = 14.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                Modifier.size(19.dp).clip(CircleShape)
                                    .background(if (communicationStyle == style) MainText else Color.Transparent)
                                    .then(if (communicationStyle == style) Modifier.padding(5.dp).background(Surface1, CircleShape) else Modifier)
                            )
                        }
                        if (index != styles.lastIndex) HorizontalDivider(color = Surface3.copy(alpha = .45f))
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(tr("Instructions", "Инструкции"), color = MainText, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(tr("Add preferences or rules you want the AI to follow.", "Добавьте пожелания или правила, которых ИИ должен придерживаться."), color = MutedText, fontSize = 13.sp)
                OutlinedTextField(
                    value = instructions,
                    onValueChange = onInstructionsChange,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 145.dp),
                    placeholder = { Text(tr("For example: explain difficult things step by step...", "Например: объясняй сложные вещи пошагово..."), color = MutedText) },
                    shape = RoundedCornerShape(20.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = MainText,
                        unfocusedTextColor = MainText,
                        focusedBorderColor = Surface3,
                        unfocusedBorderColor = Surface3,
                        focusedContainerColor = Surface1,
                        unfocusedContainerColor = Surface1,
                        cursorColor = MainText
                    )
                )
            }
        }
    }
}

@Composable
private fun AuthWelcomePage(
    tr: (String, String) -> String,
    onGoogle: () -> Unit,
    onEmail: () -> Unit,
    onLogin: () -> Unit,
    onSkip: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().background(AppBg).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 26.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.weight(1f))
        Text("OverlayAI", color = MainText, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(
            tr("Your AI space, ready when you are", "Твоё пространство с ИИ начинается здесь"),
            color = MutedText, fontSize = 14.sp
        )
        Spacer(Modifier.height(42.dp))
        Button(
            onClick = onGoogle,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF1F1F1), contentColor = Color(0xFF171717))
        ) {
            Icon(Icons.Default.AccountCircle, null, modifier = Modifier.size(21.dp))
            Spacer(Modifier.width(10.dp))
            Text(tr("Continue with Google", "Продолжить с Google"), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(13.dp))
        OutlinedButton(
            onClick = onEmail,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(28.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, Surface3),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MainText)
        ) {
            Icon(Icons.Default.Email, null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(tr("Create account with password", "Создать аккаунт с паролем"), fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(25.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Already have an account?", "Уже есть аккаунт?"), color = MutedText, fontSize = 13.sp)
            TextButton(onClick = onLogin) { Text(tr("Sign in", "Войти"), color = MainText, fontWeight = FontWeight.SemiBold) }
        }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onSkip) {
            Text(tr("Continue without an account for now", "Пока продолжить без аккаунта"), color = MutedText, fontSize = 12.sp)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun AuthEmailPage(
    tr: (String, String) -> String,
    isLogin: Boolean,
    email: String,
    onEmailChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    confirmPassword: String,
    onConfirmPasswordChange: (String) -> Unit,
    error: String,
    loading: Boolean,
    onBack: () -> Unit,
    onSwitchMode: () -> Unit,
    onSubmit: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().background(AppBg).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(horizontal = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.fillMaxWidth().height(58.dp), contentAlignment = Alignment.Center) {
            IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(Icons.Default.ArrowBack, tr("Back", "Назад"), tint = MainText)
            }
            Text("OverlayAI", color = MainText, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(35.dp))
        Text(
            if (isLogin) tr("Welcome back", "С возвращением") else tr("Create your account", "Создать аккаунт"),
            color = MainText, fontSize = 25.sp, fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(9.dp))
        Text(
            if (isLogin) tr("Sign in with your email and password.", "Войди с помощью почты и пароля.")
            else tr("Use your email and choose a password.", "Укажи почту и придумай пароль."),
            color = MutedText, fontSize = 13.sp
        )
        Spacer(Modifier.height(30.dp))
        OutlinedTextField(
            value = email, onValueChange = onEmailChange, modifier = Modifier.fillMaxWidth(),
            singleLine = true, label = { Text(tr("Email", "Электронная почта")) },
            shape = RoundedCornerShape(22.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = MainText, unfocusedTextColor = MainText,
                focusedBorderColor = Surface3, unfocusedBorderColor = Surface3,
                focusedContainerColor = Surface1, unfocusedContainerColor = Surface1,
                focusedLabelColor = MutedText, unfocusedLabelColor = MutedText, cursorColor = MainText
            )
        )
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = password, onValueChange = onPasswordChange, modifier = Modifier.fillMaxWidth(),
            singleLine = true, label = { Text(tr("Password", "Пароль")) },
            visualTransformation = PasswordVisualTransformation(),
            shape = RoundedCornerShape(22.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = MainText, unfocusedTextColor = MainText,
                focusedBorderColor = Surface3, unfocusedBorderColor = Surface3,
                focusedContainerColor = Surface1, unfocusedContainerColor = Surface1,
                focusedLabelColor = MutedText, unfocusedLabelColor = MutedText, cursorColor = MainText
            )
        )
        if (!isLogin) {
            Spacer(Modifier.height(14.dp))
            OutlinedTextField(
                value = confirmPassword, onValueChange = onConfirmPasswordChange, modifier = Modifier.fillMaxWidth(),
                singleLine = true, label = { Text(tr("Repeat password", "Повтори пароль")) },
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(22.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = MainText, unfocusedTextColor = MainText,
                    focusedBorderColor = Surface3, unfocusedBorderColor = Surface3,
                    focusedContainerColor = Surface1, unfocusedContainerColor = Surface1,
                    focusedLabelColor = MutedText, unfocusedLabelColor = MutedText, cursorColor = MainText
                )
            )
        }
        if (error.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            Text(error, color = Danger, fontSize = 13.sp, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(22.dp))
        Button(
            onClick = onSubmit, enabled = !loading, modifier = Modifier.fillMaxWidth().height(54.dp),
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE7E7E8), contentColor = AppBg)
        ) {
            Text(if (loading) tr("Please wait...", "Подождите...") else if (isLogin) tr("Sign in", "Войти") else tr("Create account", "Создать аккаунт"), fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(16.dp))
        TextButton(onClick = onSwitchMode) {
            Text(
                if (isLogin) tr("New here? Create an account", "Впервые здесь? Создать аккаунт")
                else tr("Already registered? Sign in", "Уже зарегистрирован? Войти"),
                color = MutedText, fontSize = 13.sp
            )
        }
        Spacer(Modifier.height(28.dp))
        Text(
            tr("Your password is hidden while typing.", "Пароль скрыт при вводе."),
            color = MutedText, fontSize = 12.sp
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun AccountPage(tr: (String, String) -> String, username: String, email: String, avatarUri: String?, onBack: () -> Unit, onAvatar: () -> Unit, onRename: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
        PageHeader(tr("Account", "Аккаунт"), onBack)
        Spacer(Modifier.height(38.dp))
        Box(Modifier.align(Alignment.CenterHorizontally).size(112.dp)) {
            AvatarView(avatarUri, username, 112.dp)
            Box(Modifier.align(Alignment.BottomEnd).size(34.dp).clip(CircleShape).background(Color(0xFFE7E7E8)).clickable { onAvatar() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Add, tr("Choose avatar", "Выбрать аватар"), tint = AppBg, modifier = Modifier.size(21.dp))
            }
        }
        Spacer(Modifier.height(30.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Surface1).padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 17.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Email", "Электронная почта"), color = MainText, fontSize = 14.sp)
                Spacer(Modifier.weight(1f))
                Text(email.ifBlank { tr("Not signed in", "Не выполнен вход") }, color = MutedText, fontSize = 13.sp)
            }
            HorizontalDivider(color = Surface3.copy(alpha = .5f))
            Row(Modifier.fillMaxWidth().clickable { onRename() }.padding(vertical = 17.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Username", "Имя пользователя"), color = MainText, fontSize = 14.sp)
                Spacer(Modifier.weight(1f))
                Text(username, color = MutedText, fontSize = 13.sp)
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Default.ChevronRight, null, tint = MutedText, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun SimplePage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
        PageHeader(title, onBack)
        Spacer(Modifier.height(22.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Surface1).padding(16.dp), content = content)
    }
}

@Composable
private fun PageHeader(title: String, onBack: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(58.dp), contentAlignment = Alignment.Center) {
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.CenterStart)) { Icon(Icons.Default.ArrowBack, "Back", tint = MainText) }
        Text(title, color = MainText, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SettingsRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, onClick: () -> Unit, danger: Boolean = false) {
    Row(Modifier.fillMaxWidth().clickable { onClick() }.padding(vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (danger) Danger else MainText, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(13.dp))
        Text(label, color = if (danger) Danger else MainText, fontSize = 14.sp, modifier = Modifier.weight(1f))
        if (value.isNotEmpty() && value != "›") Text(value, color = MutedText, fontSize = 13.sp)
        if (value == "›") Icon(Icons.Default.ChevronRight, null, tint = MutedText, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SelectRow(label: String, trailing: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).clickable { onClick() }.padding(horizontal = 12.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = MainText, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text(trailing, color = MutedText, fontSize = 16.sp)
    }
}

@Composable
private fun PrimaryButton(label: String, onClick: () -> Unit) {
    Button(onClick = onClick, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE7E7E8), contentColor = AppBg), shape = RoundedCornerShape(24.dp)) {
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}



@Composable
private fun AttachmentThumbnail(uriString: String, onPreview: () -> Unit, onRemove: () -> Unit) {
    val context = LocalContext.current
    val isImage = remember(uriString) {
        context.contentResolver.getType(Uri.parse(uriString))?.startsWith("image/") == true
    }
    val bitmap = remember(uriString) {
        if (!isImage) null else runCatching {
            context.contentResolver.openInputStream(Uri.parse(uriString))?.use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }
    Box(
        Modifier.size(58.dp).clip(RoundedCornerShape(13.dp)).background(Surface2)
    ) {
        if (bitmap != null) {
            Image(
                bitmap.asImageBitmap(),
                contentDescription = "Selected image",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clickable { onPreview() }
            )
        } else {
            Box(Modifier.fillMaxSize().clickable { onPreview() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Default.AttachFile, null, tint = MutedText, modifier = Modifier.size(23.dp))
            }
        }
        Box(
            Modifier.align(Alignment.TopEnd).padding(3.dp).size(17.dp).clip(CircleShape)
                .background(Color(0xCC111111)).clickable { onRemove() },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Close, "Remove attachment", tint = Color.White, modifier = Modifier.size(12.dp))
        }
    }
}

@Composable
private fun AttachmentPreview(uriString: String) {
    val context = LocalContext.current
    val bitmap = remember(uriString) {
        runCatching {
            context.contentResolver.openInputStream(Uri.parse(uriString))?.use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap.asImageBitmap(),
            contentDescription = "Attached image",
            modifier = Modifier.widthIn(max = 240.dp).heightIn(max = 220.dp).clip(RoundedCornerShape(18.dp))
        )
    }
}

@Composable
private fun AvatarView(uri: String?, username: String, size: androidx.compose.ui.unit.Dp) {
    val context = LocalContext.current
    val bitmap = remember(uri) {
        if (uri.isNullOrBlank()) null else runCatching {
            val parsed = Uri.parse(uri)
            if (parsed.scheme == "file") BitmapFactory.decodeFile(parsed.path)
            else context.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }
    Box(Modifier.size(size).clip(CircleShape).background(Surface3), contentAlignment = Alignment.Center) {
        if (bitmap != null) {
            Image(bitmap.asImageBitmap(), contentDescription = "Avatar", modifier = Modifier.fillMaxSize())
        } else {
            Text(username.take(1).uppercase(), color = MainText, fontSize = (size.value * .38f).sp, fontWeight = FontWeight.Bold)
        }
    }
}