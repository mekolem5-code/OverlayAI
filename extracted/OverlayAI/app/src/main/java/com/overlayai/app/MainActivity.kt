package com.overlayai.app

import android.os.Bundle
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class Chat(val id: String, val messages: List<String>)
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { OverlayApp(this) } }
}
private val bg = Color(0xff080808)
private val panel = Color(0xff232426)
private val blue = Color(0xff345cff)
@Composable fun OverlayApp(context: Context) {
    val prefs = remember { context.getSharedPreferences("overlay", Context.MODE_PRIVATE) }
    var chats by remember { mutableStateOf(runCatching {
        val a = JSONArray(prefs.getString("chats", "[]")); (0 until a.length()).map { i ->
            val o = a.getJSONObject(i); val m = o.getJSONArray("messages"); Chat(o.getString("id"), (0 until m.length()).map { m.getString(it) })
        }
    }.getOrDefault(emptyList())) }
    fun saveChats(value: List<Chat>) {
        chats = value
        val a = JSONArray(); value.forEach { c -> a.put(JSONObject().put("id", c.id).put("messages", JSONArray(c.messages))) }
        prefs.edit().putString("chats", a.toString()).apply()
    }
    var screen by remember { mutableStateOf("chat") }
    var drawer by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var modelMenu by remember { mutableStateOf(false) }
    var model by remember { mutableStateOf(prefs.getString("model", "Default") ?: "Default") }
    var thinking by remember { mutableStateOf(prefs.getBoolean("thinking", false)) }
    var memory by remember { mutableStateOf(prefs.getBoolean("memory", false)) }
    var lang by remember { mutableStateOf(prefs.getString("lang", "English") ?: "English") }
    var name by remember { mutableStateOf(prefs.getString("name", "User") ?: "User") }
    var about by remember { mutableStateOf(prefs.getString("about", "") ?: "") }
    var instruction by remember { mutableStateOf(prefs.getString("instruction", "") ?: "") }
    var style by remember { mutableStateOf(prefs.getString("style", "Default") ?: "Default") }
    var enabled by remember { mutableStateOf(prefs.getBoolean("custom", true)) }
    var confirm by remember { mutableStateOf(false) }
    var attachment by remember { mutableStateOf("") }
    val ru = lang == "Русский"
    fun tr(en: String, rus: String) = if (ru) rus else en
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) attachment = uri.toString()
    }
    fun newChat() { current = null; input = ""; attachment = ""; drawer = false; screen = "chat" }
    BackHandler(drawer || screen != "chat") { if (drawer) drawer = false else screen = if (screen == "settings") "chat" else "settings" }
    MaterialTheme(colorScheme = darkColorScheme(primary = blue, background = bg, surface = panel)) {
        Box(Modifier.fillMaxSize().background(bg)) {
            if (screen == "chat") {
                Column(Modifier.fillMaxSize().padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { drawer = true }) { Icon(Icons.Default.Menu, "History") }
                        Box {
                            TextButton(onClick = { modelMenu = true }) { Text("$model ▾", color = Color.White, fontSize = 18.sp) }
                            DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                                listOf("Default", "GPT", "Claude", "Gemini").forEach { m -> DropdownMenuItem(text = { Text(m) }, onClick = { model = m; prefs.edit().putString("model", m).apply(); modelMenu = false }) }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        IconButton(onClick = { newChat() }) { Icon(Icons.Default.AddComment, "New chat") }
                    }
                    val messages = chats.find { it.id == current }?.messages ?: emptyList()
                    if (messages.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("Hello", fontSize = 30.sp, color = Color.White) }
                    else LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(messages) { msg -> Text(msg, Modifier.fillMaxWidth().background(panel, RoundedCornerShape(16.dp)).padding(14.dp), color = Color.White) }
                    }
                    if (attachment.isNotEmpty()) TextButton(onClick = { attachment = "" }) { Text(tr("Attachment ×", "Вложение ×")) }
                    Row(Modifier.fillMaxWidth().background(panel, RoundedCornerShape(28.dp)).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.Add, "Attach") }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                listOf(tr("Gallery", "Галерея") to "image/*", tr("File", "Файл") to "*/*", tr("Video", "Видео") to "video/*").forEach { (label, mime) ->
                                    DropdownMenuItem(text = { Text(label) }, onClick = { menu = false; picker.launch(mime) })
                                }
                                HorizontalDivider()
                                listOf(false, true).forEach { t -> DropdownMenuItem(text = { Text((if (t) tr("Thinking", "Размышление") else tr("Fast", "Быстрый")) + if (thinking == t) " ✓" else "") }, onClick = { thinking = t; prefs.edit().putBoolean("thinking", t).apply(); menu = false }) }
                            }
                        }
                        TextField(value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f), placeholder = { Text(tr("How can I help you today?", "Чем могу помочь?")) }, colors = TextFieldDefaults.colors(focusedContainerColor = panel, unfocusedContainerColor = panel, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent), maxLines = 4)
                        IconButton(onClick = {
                            if (input.isNotBlank() || attachment.isNotEmpty()) {
                                val id = current ?: UUID.randomUUID().toString()
                                val msg = input.trim() + if (attachment.isNotEmpty()) "\n[Attachment: $attachment]" else ""
                                val old = chats.find { it.id == id }
                                val updated = Chat(id, (old?.messages ?: emptyList()) + msg)
                                saveChats(listOf(updated) + chats.filter { it.id != id }); current = id; input = ""; attachment = ""
                            }
                        }) { Icon(Icons.Default.ArrowUpward, "Send") }
                    }
                }
                if (drawer) {
                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .55f)).clickable { drawer = false })
                    Column(Modifier.fillMaxHeight().width(300.dp).background(panel).padding  (16.dp)) {
                        TextButton(onClick = { drawer = false; screen = "settings" }) { Text("◉  $name  ›", color = Color.White, fontSize = 20.sp) }
                        OutlinedTextField(value = search, onValueChange = { search = it }, label = { Text("Search") }, singleLine = true)
                        TextButton(onClick = { newChat() }) { Text("⊕  New Chat") }
                        HorizontalDivider()
                        LazyColumn { items(chats.filter { it.messages.firstOrNull()?.contains(search, ignoreCase = true) == true }) { c ->
                            Text(c.messages.firstOrNull()?.take(40) ?: "Chat", Modifier.fillMaxWidth().clickable { current = c.id; drawer = false; input = "" }.padding(12.dp), color = Color.White)
                        } }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = { screen = if (screen == "settings") "chat" else "settings" }) { Icon(Icons.Default.ArrowBack, "Back") }; Text(when(screen) { "settings" -> "Settings"; "account" -> "Account"; "personal" -> "Personalization"; "custom" -> "Customize"; else -> screen }, fontSize = 24.sp) }
                    when(screen) {
                        "settings" -> {
                            listOf("Account" to "account", "Personalization" to "personal", "About" to "About", "Terms of Service" to "Terms of Service", "Privacy Policy" to "Privacy Policy").forEach { (label, dest) -> TextButton(onClick = { screen = dest }) { Text("$label  ›") } }
                            Text("Language"); Row { listOf("English", "Русский").forEach { l -> TextButton(onClick = { lang = l; prefs.edit().putString("lang", l).apply() }) { Text(l + if (lang == l) " ✓" else "") } } }
                            Text("Theme: Black")
                            TextButton(onClick = { confirm = true }) { Text("Delete all chats", color = Color.Red) }
                        }
                        "account" -> { OutlinedTextField(name, { name = it }, label = { Text("Username") }); Button(onClick = { prefs.edit().putString("name", name).apply(); screen = "settings" }) { Text("Save") } }
                        "personal" -> { Row(verticalAlignment = Alignment.CenterVertically) { Text("Memory"); Spacer(Modifier.weight(1f)); Switch(memory, { memory = it; prefs.edit().putBoolean("memory", it).apply() }) }; TextButton(onClick = { screen = "custom" }) { Text("Customize ›") } }
                        "custom" -> {
                            OutlinedTextField(name, { name = it }, label = { Text("Name") })
                            OutlinedTextField(about, { about = it }, label = { Text("About you") })
                            listOf("Default", "Concise", "Socratic", "Formal").forEach { s -> Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(style == s, { style = s }); Text(s) } }
                            OutlinedTextField(instruction, { instruction = it }, label = { Text("Custom instructions") })
                            Row(verticalAlignment = Alignment.CenterVertically) { Text("Enable in new chat"); Spacer(Modifier.weight(1f)); Switch(enabled, { enabled = it }) }
                            Button(onClick = { prefs.edit().putString("name", name).putString("about", about).putString("instruction", instruction).putString("style", style).putBoolean("custom", enabled).apply(); screen = "personal" }) { Text("Save") }
                        }
                        else -> Text("OverlayAI 0.1 — prototype. This section is not yet configured.")
                    }
                }
            }
            if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("Delete all chats?") }, text = { Text("This cannot be undone.") }, confirmButton = { TextButton(onClick = { saveChats(emptyList()); current = null; confirm = false }) { Text("Delete") } }, dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
        }
    }
}
