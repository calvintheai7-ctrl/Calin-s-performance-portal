package ai.calvin.mobile

import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

private val CBg = Color(0xFF0B0F17)
private val CPanel = Color(0xFF141B27)
private val CPanel2 = Color(0xFF1B2636)
private val CBlue = Color(0xFF3978F6)
private val CText = Color(0xFFE9EEF7)
private val CMuted = Color(0xFF9AA9BD)
private const val CBackend = "https://calin-s-performance-portal.shadyjnr380.workers.dev"
private val CTools = listOf("Images", "Create website", "Create app", "Files", "Research", "Video", "Camera", "Voice", "Web search", "Code interpreter", "Generate documents", "Screen understanding")

private data class CLine(val role: String, val text: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalvinWorkspaceApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("calvin_workspace", 0) }
    val scope = rememberCoroutineScope()
    var lines by remember { mutableStateOf(listOf<CLine>()) }
    var history by remember { mutableStateOf(listOf<String>()) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var tools by remember { mutableStateOf(false) }
    var tool by remember { mutableStateOf("Chat") }
    var notice by remember { mutableStateOf("") }
    var html by remember { mutableStateOf<String?>(null) }
    var pendingExport by remember { mutableStateOf("") }
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var temporary by remember { mutableStateOf(false) }
    var memory by remember { mutableStateOf(prefs.getBoolean("memory", true)) }

    LaunchedEffect(Unit) {
        val saved = prefs.getString("history", "[]") ?: "[]"
        try {
            val a = JSONArray(saved)
            history = (0 until a.length()).map { a.getString(it) }
        } catch (_: Exception) { }
    }
    DisposableEffect(context) {
        val engine = TextToSpeech(context) { status -> if (status == TextToSpeech.SUCCESS) tts?.language = Locale.getDefault() }
        tts = engine
        onDispose { engine.stop(); engine.shutdown(); tts = null }
    }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            input = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
        }
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) notice = "File selected. File understanding requires a configured multimodal provider."
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        notice = if (result.resultCode == android.app.Activity.RESULT_OK) "Photo captured. Image understanding requires a configured vision provider." else "Camera cancelled."
    }
    val saveHtml = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) { uri ->
        if (uri != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(pendingExport.toByteArray()) }
                        ?: error("Unable to open destination")
                }
                notice = "HTML file exported."
            } catch (e: Exception) { notice = "Export failed: " + e.message }
        }
    }
    val saveText = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/markdown")) { uri ->
        if (uri != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(pendingExport.toByteArray()) }
                        ?: error("Unable to open destination")
                }
                notice = "Document exported."
            } catch (e: Exception) { notice = "Export failed: " + e.message }
        }
    }

    suspend fun call(path: String, payload: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val c = URL(CBackend + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 15000
            c.readTimeout = 120000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(payload.toString().toByteArray()) }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
            if (code !in 200..299) error("HTTP " + code + ": " + body)
            JSONObject(body)
        } finally { c.disconnect() }
    }

    fun startVoice() {
        try {
            speech.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Calvin")
            })
        } catch (_: Exception) { notice = "Speech recognition is unavailable." }
    }

    fun chooseTool(name: String) {
        tools = false
        tool = name
        when (name) {
            "Files" -> filePicker.launch("*/*")
            "Camera" -> try { camera.launch(Intent("android.media.action.IMAGE_CAPTURE")) } catch (_: Exception) { notice = "Camera app unavailable." }
            "Voice" -> startVoice()
            "Web search", "Research" -> {
                if (input.isBlank()) notice = "Enter a search topic in the composer first."
                else try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(input)))) } catch (_: Exception) { notice = "Browser unavailable." }
            }
            "Create website" -> notice = "Describe your website in the composer and send it to generate HTML."
            "Create app" -> notice = "App Builder can draft project source, but an automated APK packaging service is not connected yet."
            "Images", "Video", "Screen understanding" -> notice = name + " requires a provider or Android capture integration that is not configured yet."
            "Code interpreter" -> notice = "Code assistance is available; secure code execution is not connected yet."
            "Generate documents" -> notice = "Ask Calvin to draft a document, then export the response."
        }
    }

    fun send() {
        val prompt = input.trim()
        if (prompt.isEmpty() || busy) return
        input = ""
        val prior = lines
        lines = prior + CLine("user", prompt)
        scope.launch {
            busy = true
            try {
                if (tool == "Create website") {
                    val result = call("/v1/website", JSONObject().put("message", prompt))
                    val page = result.optString("html")
                    if (!page.trimStart().startsWith("<!doctype html", true) && !page.trimStart().startsWith("<html", true)) error("Website service returned invalid HTML.")
                    html = page
                    lines = lines + CLine("assistant", "Your website is ready to preview. You can export the actual HTML file.")
                } else {
                    val contextArray = JSONArray()
                    prior.takeLast(12).forEach { contextArray.put(JSONObject().put("role", it.role).put("content", it.text)) }
                    val task = when (tool) {
                        "Create app" -> "Act as a senior Android engineer. Provide a file-by-file Android Studio project plan and source code. Clearly distinguish source from a compiled APK. Request: " + prompt
                        "Generate documents" -> "Draft a complete, polished document for this request: " + prompt
                        "Code interpreter" -> "Provide code and instructions to run it. Do not claim execution. Task: " + prompt
                        else -> prompt
                    }
                    val result = call("/v1/chat", JSONObject().put("message", task).put("history", contextArray))
                    val answer = result.optString("response", "No response was returned.")
                    lines = lines + CLine("assistant", answer)
                    if (tool == "Generate documents") {
                        pendingExport = "# " + prompt.take(80) + "\n\n" + answer
                        notice = "Draft created. Use the download icon under the response to export it."
                    }
                    tts?.speak(answer, TextToSpeech.QUEUE_FLUSH, null, "calvin-response")
                }
                if (!temporary) {
                    val a = JSONArray()
                    (history + prompt).takeLast(50).forEach { a.put(it) }
                    history = (history + prompt).takeLast(50)
                    prefs.edit().putString("history", a.toString()).apply()
                }
            } catch (e: Exception) {
                lines = lines + CLine("assistant", "I couldn't complete that request. " + (e.message ?: "Service unavailable."))
            } finally { busy = false; tool = "Chat" }
        }
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = CPanel, modifier = Modifier.width(300.dp)) {
                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AutoAwesome, null, tint = CBlue, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Calvin AI", color = CText, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("Executive assistant", color = CMuted, fontSize = 11.sp)
                    }
                }
                NavigationDrawerItem(label = { Text("New chat") }, selected = false, icon = { Icon(Icons.Default.Add, null) }, onClick = { lines = emptyList(); temporary = false; scope.launch { drawerState.close() } })
                NavigationDrawerItem(label = { Text("Temporary chat") }, selected = temporary, icon = { Icon(Icons.Default.VisibilityOff, null) }, onClick = { temporary = !temporary; lines = emptyList(); scope.launch { drawerState.close() } })
                NavigationDrawerItem(label = { Text("Projects") }, selected = false, icon = { Icon(Icons.Default.Folder, null) }, onClick = { notice = "Project workspaces are planned; project file storage is not connected yet."; scope.launch { drawerState.close() } })
                HorizontalDivider(color = CPanel2, modifier = Modifier.padding(vertical = 8.dp))
                Text("RECENT PROMPTS", color = CMuted, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp))
                history.asReversed().take(20).forEach { item ->
                    Text(item, color = CText, maxLines = 1, modifier = Modifier.fillMaxWidth().clickable { input = item; scope.launch { drawerState.close() } }.padding(horizontal = 18.dp, vertical = 10.dp), fontSize = 13.sp)
                }
                Spacer(Modifier.weight(1f))
                NavigationDrawerItem(label = { Text(if (memory) "Memory on" else "Memory off") }, selected = false, icon = { Icon(Icons.Default.Psychology, null) }, onClick = { memory = !memory; prefs.edit().putBoolean("memory", memory).apply(); notice = "This setting controls local preference only; cross-chat AI memory service is not connected."; scope.launch { drawerState.close() } })
            }
        },
        gesturesEnabled = true
    ) {
        Scaffold(
            containerColor = CBg,
            topBar = {
                TopAppBar(
                    title = { Column { Text("Calvin AI", color = CText, fontWeight = FontWeight.SemiBold); Text("AI workspace", color = CMuted, fontSize = 10.sp) } },
                    navigationIcon = { IconButton(onClick = { scope.launch { drawerState.open() } }) { Icon(Icons.Default.Menu, null, tint = CText) } },
                    actions = { TextButton(onClick = { notice = "The current backend uses its configured default model. Model switching is not connected yet." }) { Text("Model", color = CMuted); Icon(Icons.Default.ExpandMore, null, tint = CMuted) } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = CBg)
                )
            },
            bottomBar = {
                Column(Modifier.fillMaxWidth().background(CBg).padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Row(Modifier.fillMaxWidth().background(CPanel, RoundedCornerShape(26.dp)).padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.Bottom) {
                        IconButton(onClick = { tools = true }) { Icon(Icons.Default.Add, "Tools", tint = CMuted) }
                        TextField(
                            value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f),
                            placeholder = { Text("Message Calvin…", color = CMuted) }, maxLines = 5,
                            colors = TextFieldDefaults.colors(
                                focusedTextColor = CText, unfocusedTextColor = CText,
                                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                                cursorColor = CBlue
                            )
                        )
                        IconButton(onClick = { startVoice() }) { Icon(Icons.Default.Mic, "Voice input", tint = CMuted) }
                        IconButton(onClick = { send() }, enabled = input.isNotBlank() && !busy, modifier = Modifier.size(42.dp).background(CBlue, CircleShape)) {
                            Icon(Icons.Default.ArrowUpward, "Send", tint = Color.White)
                        }
                    }
                    Text("Calvin can make mistakes. Verify important information.", color = CMuted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 5.dp))
                }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                if (notice.isNotBlank()) {
                    Surface(color = CPanel2, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp)) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(notice, color = CText, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = { notice = "" }) { Icon(Icons.Default.Close, null, tint = CMuted) }
                        }
                    }
                }
                if (lines.isEmpty()) {
                    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Icon(Icons.Default.AutoAwesome, null, tint = CBlue, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(18.dp))
                        Text("What can I help you with?", color = CText, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                        Text("Ask, create, research, code, or explore an idea.", color = CMuted, fontSize = 13.sp)
                        Spacer(Modifier.height(24.dp))
                        listOf("Explain a complex idea", "Research a topic", "Create a website for my business").forEach { suggestion ->
                            Surface(color = CPanel, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { input = suggestion }) {
                                Text(suggestion, color = CText, modifier = Modifier.padding(14.dp), fontSize = 13.sp)
                            }
                        }
                    }
                } else {
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(lines) { line ->
                            val user = line.role == "user"
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.End else Arrangement.Start) {
                                if (!user) Icon(Icons.Default.AutoAwesome, null, tint = CBlue, modifier = Modifier.padding(end = 8.dp).size(22.dp))
                                Column(Modifier.widthIn(max = 310.dp).background(if (user) Color(0xFF1C355B) else CBg, RoundedCornerShape(15.dp)).padding(12.dp)) {
                                    Text(line.text, color = CText, fontSize = 14.sp, lineHeight = 21.sp)
                                    if (!user) Row {
                                        IconButton(onClick = { tts?.speak(line.text, TextToSpeech.QUEUE_FLUSH, null, "calvin-voice") }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.VolumeUp, null, tint = CMuted) }
                                        IconButton(onClick = { pendingExport = line.text; saveText.launch("calvin-response.md") }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.FileDownload, null, tint = CMuted) }
                                        IconButton(onClick = {
                                            val share = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, line.text) }
                                            context.startActivity(Intent.createChooser(share, "Share response"))
                                        }, modifier = Modifier.size(32.dp)) { Icon(Icons.Default.Share, null, tint = CMuted) }
                                    }
                                }
                            }
                        }
                        if (busy) item { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(18.dp), color = CBlue, strokeWidth = 2.dp); Spacer(Modifier.width(10.dp)); Text("Calvin is thinking…", color = CMuted, fontSize = 12.sp) } }
                    }
                }
            }
        }
    }

    if (tools) {
        AlertDialog(
            onDismissRequest = { tools = false }, containerColor = CPanel,
            title = { Text("Tools", color = CText) },
            text = {
                LazyColumn(Modifier.heightIn(max = 480.dp)) {
                    items(CTools) { name ->
                        Row(Modifier.fillMaxWidth().clickable { chooseTool(name) }.padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Build, null, tint = CBlue)
                            Spacer(Modifier.width(12.dp))
                            Text(name, color = CText)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { tools = false }) { Text("Close", color = CBlue) } }
        )
    }

    if (html != null) {
        Dialog(onDismissRequest = { html = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize().padding(10.dp), color = Color.White, shape = RoundedCornerShape(16.dp)) {
                Column {
                    Row(Modifier.fillMaxWidth().background(CPanel).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Website preview", color = CText, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { pendingExport = html ?: ""; saveHtml.launch("calvin-website.html") }) { Text("Export HTML", color = Color(0xFF9FC0FF)) }
                        IconButton(onClick = { notice = "Export the HTML file, then open it in Chrome from your downloads." }) { Icon(Icons.Default.OpenInBrowser, null, tint = CText) }
                        IconButton(onClick = { html = null }) { Icon(Icons.Default.Close, null, tint = CText) }
                    }
                    AndroidView(factory = { viewContext -> WebView(viewContext).apply { webViewClient = WebViewClient(); settings.javaScriptEnabled = true; loadDataWithBaseURL(null, html ?: "", "text/html", "UTF-8", null) } }, modifier = Modifier.fillMaxSize())
                }
            }
        }
    }
}
