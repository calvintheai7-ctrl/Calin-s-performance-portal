package ai.calvin.mobile

import android.content.Intent
import android.app.Activity
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.net.URLEncoder
import java.util.Locale
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import org.json.JSONArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DEFAULT_BACKEND_URL = "https://calin-s-performance-portal.shadyjnr380.workers.dev"

private val Navy = Color(0xFF07111F)
private val Panel = Color(0xFF12243A)
private val PanelRaised = Color(0xFF182D45)
private val Cyan = Color(0xFF45DDF5)
private val Muted = Color(0xFF9CB0C5)

private val modules = listOf(
    "Home", "AI Chat", "AI Council", "Prediction Lab", "Mathematics Lab",
    "Research Centre", "Opportunity Hunter", "Autonomous Agent", "Vision Centre",
    "Voice Centre", "Night Watch", "Developer Studio", "App Builder",
    "Website Builder", "Deployment Centre", "Business Intelligence", "Documents",
    "Knowledge Library", "Model Centre", "Plugin Centre", "Security Centre", "Task Manager",
    "Project Manager", "Diagnostics", "Settings"
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CalvinApp() }
    }
}

@Composable
fun CalvinApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("calvin_local", 0) }
    var page by remember { mutableStateOf("Home") }
    var search by remember { mutableStateOf("") }
    var input by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("Choose a module. Its available actions are shown here.") }
    var tasks by remember {
        mutableStateOf(prefs.getStringSet("tasks", emptySet())?.toList() ?: emptyList())
    }
    var notes by remember {
        mutableStateOf(prefs.getStringSet("notes", emptySet())?.toList() ?: emptyList())
    }
    var watchEnabled by remember { mutableStateOf(false) }
    var backendUrl by remember { mutableStateOf((prefs.getString("backend_url", null)?.takeIf { it.isNotBlank() } ?: DEFAULT_BACKEND_URL)) }
    var backendBusy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ttsEngine = remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(context) {
        val engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsEngine.value?.let { ready ->
                    ready.language = Locale.US
                    ready.setPitch(1.12f)
                    ready.setSpeechRate(1.02f)
                    ready.voices?.firstOrNull { it.name.contains("male", ignoreCase = true) && it.locale.language == "en" }?.let { ready.voice = it }
                }
            }
        }
        ttsEngine.value = engine
        onDispose { engine.stop(); engine.shutdown(); ttsEngine.value = null }
    }
    val speechLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if (spoken.isNotBlank()) {
                page = "AI Chat"
                input = spoken
                val history = try { JSONArray(prefs.getString("chat_history", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
                callCalvinBackend("/v1/chat", JSONObject().put("message", spoken).put("history", history), "response")
                input = ""
            }
        }
    }

    fun callCalvinBackend(path: String, payload: JSONObject, responseField: String? = null) {
        val base = backendUrl.trim().trimEnd('/')
        if (!base.startsWith("https://")) {
            output = "Set your free Cloudflare Worker HTTPS address in Settings first."
            return
        }
        scope.launch {
            backendBusy = true
            output = "CALVIN is thinking…"
            output = withContext(Dispatchers.IO) {
                var connection: HttpURLConnection? = null
                try {
                    connection = (URL(base + path).openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 15000
                        readTimeout = 120000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    }
                    connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                    val code = connection.responseCode
                    val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                    val raw = stream?.bufferedReader()?.use { it.readText() } ?: "No response body"
                    if (code !in 200..299) "CALVIN AI service returned HTTP $code: $raw"
                    else {
                        val json = JSONObject(raw)
                        if (responseField != null && json.has(responseField)) {
                            val answer = json.optString(responseField)
                            if (path == "/v1/chat") {
                                val history = try { JSONArray(prefs.getString("chat_history", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
                                history.put(JSONObject().put("role", "user").put("content", payload.optString("message")))
                                history.put(JSONObject().put("role", "assistant").put("content", answer))
                                val trimmed = JSONArray()
                                for (i in maxOf(0, history.length() - 12) until history.length()) trimmed.put(history.getJSONObject(i))
                                prefs.edit().putString("chat_history", trimmed.toString()).apply()
                            }
                            answer
                        } else json.toString(2)
                    }
                } catch (e: Exception) {
                    "Could not reach CALVIN: ${e.message ?: e.javaClass.simpleName}. Check the Worker HTTPS URL and that it is deployed."
                } finally {
                    connection?.disconnect()
                }
            }
            if (path == "/v1/chat" || path == "/v1/council") {
                ttsEngine.value?.speak(output, TextToSpeech.QUEUE_FLUSH, null, "calvin-reply")
            }
            backendBusy = false
        }
    }

    fun saveTasks(values: List<String>) {
        tasks = values
        prefs.edit().putStringSet("tasks", values.toSet()).apply()
    }
    fun saveNotes(values: List<String>) {
        notes = values
        prefs.edit().putStringSet("notes", values.toSet()).apply()
    }
    fun shareText(title: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, "Share with"))
    }
    fun openUrl(url: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            output = "No browser app is available to open this link."
        }
    }
    fun pickFile(mime: String) {
        try {
            context.startActivity(Intent(Intent.ACTION_GET_CONTENT).apply {
                type = mime
                addCategory(Intent.CATEGORY_OPENABLE)
            })
        } catch (_: Exception) {
            output = "A compatible file picker is not available on this device."
        }
    }
    fun performAction() {
        val value = input.trim()
        when (page) {
            "AI Chat" -> {
                if (value.isBlank()) output = "Type a message first."
                else {
                    val history = try { JSONArray(prefs.getString("chat_history", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
                    callCalvinBackend("/v1/chat", JSONObject().put("message", value).put("history", history), "response")
                    input = ""
                }
            }
            "AI Council" -> {
                if (value.isBlank()) output = "Enter a question for the council."
                else callCalvinBackend("/v1/council", JSONObject().put("message", value), "synthesis")
            }
            "Prediction Lab", "Business Intelligence" -> {
                pickFile("text/*")
                output = "Choose a CSV or text dataset in the file picker. Dataset parsing and model training are not yet connected in this build."
            }
            "Mathematics Lab" -> {
                output = try { "Result: ${SafeCalculator(value).parse()}" }
                catch (_: Exception) { "Could not calculate that expression. Use numbers and +, -, *, /, parentheses, and decimals." }
            }
            "Research Centre" -> {
                if (value.isBlank()) output = "Enter a research topic first."
                else openUrl("https://www.google.com/search?q=" + URLEncoder.encode(value, "UTF-8"))
            }
            "Opportunity Hunter" -> {
                if (value.isBlank()) output = "Enter a business type, website, or market to investigate."
                else {
                    if (value.startsWith("https://") || value.startsWith("http://")) {
                        callCalvinBackend("/v1/opportunities/scan", JSONObject().put("url", value))
                    } else {
                        output = "Opening public web research for: $value. For automated site checks, enter a public website URL and connect your CALVIN server."
                        openUrl("https://www.google.com/search?q=" + URLEncoder.encode(value + " website accessibility broken links business", "UTF-8"))
                    }
                }
            }
            "Autonomous Agent" -> {
                if (value.isBlank()) output = "Describe the outcome you want Calvin to achieve."
                else {
                    val task = "Act as my task-execution agent. Goal: $value. Break this into practical steps, carry out any reasoning or work you can complete in this chat, and return the completed work. Do not claim to have used external tools, changed files, or completed actions unless you actually did. If a step requires an unavailable integration or my approval, identify that exact blocker and continue with the remaining steps."
                    callCalvinBackend("/v1/chat", JSONObject().put("message", task), "response")
                    input = ""
                }
            }
            "Vision Centre" -> {
                pickFile("image/*")
                output = "Select an image from your Infinix gallery or files. Image understanding needs an AI vision provider; this local shell does not claim to analyse it yet."
            }
            "Voice Centre" -> {
                try {
                    speechLauncher.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to CALVIN")
                    })
                } catch (_: Exception) {
                    output = "No speech recognition service is installed or available."
                }
            }
            "Night Watch" -> {
                output = "Night Watch is not active in this build. No camera or microphone monitoring is running. This screen is informational only; it will not pretend to watch in the background."
            }
            "Developer Studio", "App Builder", "Website Builder" -> {
                if (value.isBlank()) output = "Describe what you want to build first."
                else {
                    val artifact = when (page) {
                        "Website Builder" -> "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>Project</title></head><body><main><h1>Project starter</h1><p>${value}</p></main></body></html>"
                        "App Builder" -> "ANDROID APP PROJECT BRIEF\n\n$value\n\nScreens, user flows, data model, permissions, and tests should be specified before implementation."
                        else -> "// CALVIN developer brief\n// $value\n\n// Add implementation, tests, and documentation."
                    }
                    output = "Starter content prepared. Use Share result to send it to an editor or save it to a compatible app."
                    shareText("$page starter", artifact)
                }
            }
            "Deployment Centre" -> {
                output = "Opening the project build and deployment workflow. Deployment requires a configured repository and hosting credentials."
                openUrl("https://github.com/calvintheai7-ctrl/Calin-s-performance-portal/actions")
            }
            "Documents" -> {
                if (value.isBlank()) output = "Enter text to create a shareable document."
                else { shareText("CALVIN document", value); output = "Share sheet opened. Choose an app to save or send your document." }
            }
            "Knowledge Library" -> {
                if (value.isBlank()) output = "Enter a note to save to your on-device library."
                else { saveNotes(notes + value); input = ""; output = "Saved on this device. Notes: ${notes.size}" }
            }
            "Model Centre" -> {
                output = "CALVIN uses its free Cloudflare AI model by default. Open Plugin Centre to configure an additional provider on your backend."
            }
            "Plugin Centre" -> {
                val providers = listOf(
                    "OpenAI API — https://platform.openai.com/api-keys",
                    "Groq — https://console.groq.com/keys",
                    "OpenRouter — https://openrouter.ai/keys",
                    "Together AI — https://api.together.ai/settings/api-keys",
                    "Cerebras — https://cloud.cerebras.ai/",
                    "DeepSeek — https://platform.deepseek.com/api_keys"
                )
                output = "AI PROVIDER PLUGINS\\n\\n" + providers.joinToString("\\n") +
                    "\\n\\nCreate a provider key only if you accept its pricing and terms. Add it as a Cloudflare Worker secret using the matching name in the website's Plugins section. Never paste API keys into this app. Open the provider site you want to connect."
                openUrl("https://calvin-the-ai.hf.space")
            }
            "Security Centre", "Settings" -> {
                try {
                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                    output = "Opened Android app settings. Review CALVIN permissions and storage there."
                } catch (_: Exception) { output = "Android app settings could not be opened." }
            }
            "Project Manager" -> {
                if (value.isBlank()) output = "Enter a project name or milestone."
                else { saveTasks(tasks + "Project: $value"); output = "Project item saved to your local task list." }
            }
            "Diagnostics" -> {
                val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
                output = "CALVIN diagnostics\nApp version: $version\nAndroid SDK: ${android.os.Build.VERSION.SDK_INT}\nDevice: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\nLocal task records: ${tasks.size}\nSaved notes: ${notes.size}\nAI backend: ${if (backendUrl.isBlank()) "not configured" else backendUrl}"
            }
            else -> output = "Select a module to see its available actions."
        }
    }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val menuGroups = linkedMapOf(
        "CORE AI" to listOf("Home", "AI Chat", "AI Council", "Autonomous Agent"),
        "INTELLIGENCE" to listOf("Research Centre", "Prediction Lab", "Mathematics Lab", "Business Intelligence", "Opportunity Hunter"),
        "WORKSPACE" to listOf("Task Manager", "Project Manager", "Documents", "Knowledge Library"),
        "CREATE & MEDIA" to listOf("Developer Studio", "App Builder", "Website Builder", "Vision Centre", "Voice Centre"),
        "DEVICE & SETTINGS" to listOf("Night Watch", "Model Centre", "Plugin Centre", "Deployment Centre", "Security Centre", "Diagnostics", "Settings")
    )
    MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Navy, surface = Panel)) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(
                    drawerContainerColor = Panel,
                    drawerContentColor = Color.White,
                    modifier = Modifier.fillMaxHeight().safeDrawingPadding().widthIn(min = 270.dp, max = 320.dp)
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        item {
                            Text("CALVIN THE AI", color = Cyan, fontSize = 19.sp, fontWeight = FontWeight.Black,
                                modifier = Modifier.padding(start = 12.dp, top = 24.dp, bottom = 4.dp))
                            Text("YOUR PRIVATE WORKSPACE", color = Muted, fontSize = 10.sp,
                                modifier = Modifier.padding(start = 12.dp, bottom = 14.dp))
                        }
                        menuGroups.forEach { (group, entries) ->
                            item {
                                Text(group, color = Cyan, fontWeight = FontWeight.Bold, fontSize = 11.sp,
                                    modifier = Modifier.padding(start = 12.dp, top = 12.dp, bottom = 5.dp))
                            }
                            items(entries.filter { it != "Home" }) { entry ->
                                NavigationDrawerItem(
                                    label = { Text(entry, fontSize = 14.sp) },
                                    selected = page == entry,
                                    onClick = {
                                        page = entry
                                        input = ""
                                        output = "Ready: $entry"
                                        scope.launch { drawerState.close() }
                                    },
                                    colors = NavigationDrawerItemDefaults.colors(
                                        selectedContainerColor = Cyan,
                                        selectedTextColor = Navy,
                                        unselectedTextColor = Muted
                                    ),
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                        }
                    }
                }
            }
        ) {
            Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0B1A2B), Navy, Color(0xFF050C16)))).safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { scope.launch { drawerState.open() } }) {
                        Icon(Icons.Default.Menu, contentDescription = "Open menu", tint = Cyan)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("CALVIN THE AI", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
                        Text("GENERATION 3 • PRIVATE EDITION", color = Cyan, fontSize = 10.sp, letterSpacing = 1.sp)
                    }
                    Text("LOCAL", color = Muted, fontSize = 10.sp)
                }
                OutlinedTextField(
                    value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(),
                    singleLine = true, placeholder = { Text("Find a tool…", color = Muted) },
                    leadingIcon = { Icon(Icons.Default.Search, null) }
                )
                if (search.isNotBlank()) {
                    LazyColumn(Modifier.heightIn(max = 170.dp).fillMaxWidth()) {
                        items(modules.filter { it.contains(search, true) }) { entry ->
                            Text(entry, color = Cyan, modifier = Modifier.fillMaxWidth().clickable {
                                page = entry; search = ""; input = ""; output = "Ready: $entry"
                            }.padding(12.dp))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(page.uppercase(Locale.ROOT), color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { page = "Home"; input = ""; output = "Ready: Home" }) { Text("Home", color = Muted) }
                }
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    if (page == "Home") {
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = PanelRaised), shape = RoundedCornerShape(24.dp), elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)) {
                                Column(Modifier.fillMaxWidth().padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("Your personal AI", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                                    Text("Chat, speak, share what is on screen, and ask Calvin to help you get things done.", color = Muted)
                                    Text("THINK  •  CREATE  •  ORGANISE  •  SOLVE", color = Cyan, fontSize = 11.sp, letterSpacing = 1.sp)
                                    Button(onClick = { page = "AI Chat"; input = ""; output = "Ready to chat with CALVIN." }, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = RoundedCornerShape(16.dp)) {
                                        Text("Talk to CALVIN")
                                    }
                                }
                            }
                        }
                        menuGroups.forEach { (group, entries) ->
                            item {
                                Text(group, color = Cyan, fontWeight = FontWeight.Bold, fontSize = 11.sp,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
                            }
                            items(entries.filter { it != "Home" }.chunked(2)) { pair ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    pair.forEach { entry ->
                                        Card(
                                            Modifier.weight(1f).heightIn(min = 82.dp).clickable {
                                                page = entry
                                                input = ""
                                                output = "Ready: $entry"
                                            },
                                            colors = CardDefaults.cardColors(containerColor = Panel),
                                            shape = RoundedCornerShape(18.dp), elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                                        ) {
                                            Row(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically) {
                                                Text(entry, color = Color.White, fontSize = 13.sp,
                                                    modifier = Modifier.weight(1f))
                                                Icon(Icons.Default.ChevronRight, null, tint = Cyan)
                                            }
                                        }
                                    }
                                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = Panel),
                                shape = RoundedCornerShape(14.dp)) {
                                Column(Modifier.fillMaxWidth().padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("BATTERY & PRIVACY", color = Cyan, fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold)
                                    Text("CALVIN does not run a background camera, microphone, location tracker, or battery-draining wake lock in this build.",
                                        color = Color.White, fontSize = 13.sp)
                                    Text("Features run only when you open and use them. Android may still use battery for network requests, speech recognition, and text-to-speech while active.",
                                        color = Muted, fontSize = 12.sp)
                                }
                            }
                        }
                    } else if (page == "Task Manager") {
                        item { TaskManager(tasks, { saveTasks(it) }, input, { input = it }) }
                    } else if (page == "Settings") {
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                    Text("CALVIN SERVER", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                    Text("This phone is preconnected to your CALVIN Cloudflare Worker. You can change the HTTPS address here if you deploy a different server. CALVIN does not start background camera or microphone monitoring, keep the CPU awake, or request unrestricted battery use.", color = Muted)
                                    OutlinedTextField(value = backendUrl, onValueChange = { backendUrl = it },
                                        modifier = Modifier.fillMaxWidth(), label = { Text("Server HTTPS URL") },
                                        placeholder = { Text("https://your-worker.workers.dev") }, singleLine = true)
                                    Button(onClick = {
                                        backendUrl = backendUrl.trim().trimEnd('/')
                                        prefs.edit().putString("backend_url", backendUrl).apply()
                                        output = if (backendUrl.startsWith("https://")) "Server address saved on this phone. Use AI Chat to test the connection." else "A secure https:// address is required."
                                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Save server address") }
                                    Text(output, color = Color.White, fontSize = 13.sp)
                                    Text("Battery-friendly by design: no always-running background service, no wake lock, and no battery-optimization exemption request. Network and speech features use power only while active. The private Worker uses the free Cloudflare Workers AI model when its AI binding is configured.", color = Muted, fontSize = 12.sp)
                                }
                            }
                        }
                    } else if (page == "Knowledge Library") {
                        item { FeatureCard(page, moduleDescription(page), input, { input = it }, { performAction() }, output, busy = backendBusy) }
                        items(notes) { note ->
                            Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(note, color = Color.White, modifier = Modifier.weight(1f))
                                    IconButton(onClick = { saveNotes(notes.filterNot { it == note }) }) {
                                        Icon(Icons.Default.Delete, null, tint = Muted)
                                    }
                                }
                            }
                        }
                    } else {
                        if (page == "AI Chat" || page == "Voice Centre") {
                            item {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(onClick = {
                                        try {
                                            speechLauncher.launch(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
                                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to CALVIN")
                                            })
                                        } catch (_: Exception) { output = "Speech recognition is unavailable on this phone." }
                                    }, modifier = Modifier.weight(1f).heightIn(min = 50.dp)) { Text("Speak to Calvin") }
                                    OutlinedButton(onClick = {
                                        if (ttsEngine.value == null) output = "Phone text-to-speech is not ready yet."
                                        else ttsEngine.value?.speak(output, TextToSpeech.QUEUE_FLUSH, null, "calvin-repeat")
                                    }, modifier = Modifier.weight(1f).heightIn(min = 50.dp)) { Text("Hear reply") }
                                }
                            }
                        }
                        item {
                            FeatureCard(page, moduleDescription(page), input, { input = it }, { performAction() }, output,
                                extra = if (page == "Night Watch") "Indicator: ${if (watchEnabled) "ON" else "OFF"}" else null,
                                busy = backendBusy,
                                onShare = { if (input.isNotBlank()) shareText("CALVIN $page", input) else output = "Nothing to share yet." })
                        }
                    }
                }
                Text("CALVIN • Private workspace • Only services you configure are connected.",
                    color = Muted, fontSize = 10.sp, modifier = Modifier.padding(vertical = 8.dp))
            }
        }
    }
}

@Composable
private fun FeatureCard(
    title: String, description: String, input: String, onInput: (String) -> Unit,
    onRun: () -> Unit, output: String, extra: String? = null, busy: Boolean = false, onShare: (() -> Unit)? = null
) {
    Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp), elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(title, color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            Text(description, color = Muted, fontSize = 14.sp)
            if (extra != null) Text(extra, color = Cyan, fontSize = 12.sp)
            OutlinedTextField(
                value = input, onValueChange = onInput, modifier = Modifier.fillMaxWidth(),
                label = { Text(inputLabel(title)) }, minLines = if (title == "AI Chat" || title.contains("Builder")) 3 else 1
            )
            Button(onClick = onRun, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = RoundedCornerShape(16.dp), enabled = !busy && (title == "Night Watch" || title == "Diagnostics" || title == "Model Centre" || title == "Deployment Centre" || title == "Security Centre" || title == "Settings" || title == "Voice Centre" || input.isNotBlank())) { Text(if (busy) "CALVIN is working…" else actionLabel(title), fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
            if (onShare != null) OutlinedButton(onClick = onShare, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Share, null); Spacer(Modifier.width(7.dp)); Text("Share result")
            }
            Text(output, color = Color.White, fontSize = 12.sp)
        }
    }
}

@Composable
private fun TaskManager(tasks: List<String>, onTasks: (List<String>) -> Unit, input: String, onInput: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("TASK MANAGER", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text("Tasks are saved on this device and remain after closing the app.", color = Muted)
        OutlinedTextField(input, onInput, Modifier.fillMaxWidth(), label = { Text("New task") })
        Button(onClick = { if (input.isNotBlank()) onTasks(tasks + input.trim()) ; onInput("") }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("Add task")
        }
        if (tasks.isEmpty()) Text("No tasks yet.", color = Muted)
        tasks.forEachIndexed { index, task ->
            Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(task, color = Color.White, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onTasks(tasks.filterIndexed { i, _ -> i != index }) }) {
                        Icon(Icons.Default.Delete, null, tint = Muted)
                    }
                }
            }
        }
    }
}

private fun moduleDescription(page: String): String = when (page) {
    "AI Chat" -> "Send a prompt to CALVIN using your connected Cloudflare Workers AI model."
    "AI Council" -> "Run analyst, skeptic and strategist perspectives through CALVIN. This is role-based analysis from one model, not independent model consensus."
    "Prediction Lab" -> "Choose a dataset file. Training, validation and forecasts need the data-science engine, which is not connected yet."
    "Mathematics Lab" -> "Calculate arithmetic expressions locally. Supports +, -, *, /, parentheses and decimal numbers."
    "Research Centre" -> "Search the public web in your phone browser."
    "Opportunity Hunter" -> "Enter a public website URL to run heuristic quality checks on your connected CALVIN server. Findings are leads, not proof of defects."
    "Autonomous Agent" -> "Add a clearly described task to your on-device queue. Background execution is not enabled."
    "Vision Centre" -> "Choose an image from your phone. AI image analysis requires a connected vision provider."
    "Voice Centre" -> "Tap Speak to Calvin. Android speech recognition converts your phrase, then CALVIN can send it to your configured AI service. Background wake-word listening is not enabled."
    "Night Watch" -> "Status and privacy information only. No camera surveillance or background monitoring is active."
    "Developer Studio" -> "Prepare and share a development brief or starter code."
    "App Builder" -> "Create and share an Android app project brief."
    "Website Builder" -> "Create and share a small HTML starter page."
    "Deployment Centre" -> "Open the project's build workflow. Live deployment requires hosting credentials and infrastructure."
    "Business Intelligence" -> "Choose a dataset. Charts and analysis require the data engine."
    "Documents" -> "Type text and share it to a document or notes app."
    "Knowledge Library" -> "Save notes locally on this phone."
    "Model Centre" -> "Review provider documentation. No model provider is configured in this build."
    "Security Centre" -> "Open Android's app settings to review CALVIN permissions."
    "Project Manager" -> "Save project milestones in the local task list."
    "Diagnostics" -> "Display app, Android device and local-storage diagnostics."
    "Settings" -> "Open Android app settings to manage permissions and app storage."
    else -> "Select an action to continue."
}

private fun inputLabel(page: String): String = when (page) {
    "Mathematics Lab" -> "Expression, e.g. (12+8)/4"
    "Research Centre" -> "Research topic"
    "Opportunity Hunter" -> "Business, website or market"
    "Vision Centre" -> "Optional image note"
    "Voice Centre" -> "Optional voice prompt"
    "Documents" -> "Document text"
    "Knowledge Library" -> "Note to save"
    "Autonomous Agent" -> "Task description"
    "Project Manager" -> "Project or milestone"
    else -> "Enter your request"
}

private fun actionLabel(page: String): String = when (page) {
    "AI Chat" -> "Send to Calvin"
    "AI Council" -> "Ask AI Council"
    "Prediction Lab", "Business Intelligence" -> "Choose dataset"
    "Mathematics Lab" -> "Calculate"
    "Research Centre" -> "Search the web"
    "Opportunity Hunter" -> "Research opportunities"
    "Autonomous Agent" -> "Ask CALVIN to plan task"
    "Vision Centre" -> "Choose image"
    "Voice Centre" -> "Start voice recognition"
    "Night Watch" -> "View privacy status"
    "Developer Studio", "App Builder", "Website Builder" -> "Generate starter"
    "Deployment Centre" -> "Open build workflow"
    "Documents" -> "Share document"
    "Knowledge Library" -> "Save note"
    "Model Centre" -> "Open provider information"
    "Security Centre", "Settings" -> "Open Android settings"
    "Project Manager" -> "Save project item"
    "Diagnostics" -> "Run diagnostics"
    else -> "Run"
}

private class SafeCalculator(private val source: String) {
    private var pos = 0
    private val text = source.replace(" ", "")
    fun parse(): Double {
        val value = expression()
        if (pos != text.length || !value.isFinite()) throw IllegalArgumentException()
        return value
    }
    private fun expression(): Double {
        var value = term()
        while (pos < text.length && (text[pos] == '+' || text[pos] == '-')) {
            val op = text[pos++]
            val next = term()
            value = if (op == '+') value + next else value - next
        }
        return value
    }
    private fun term(): Double {
        var value = factor()
        while (pos < text.length && (text[pos] == '*' || text[pos] == '/')) {
            val op = text[pos++]
            val next = factor()
            if (op == '/' && next == 0.0) throw ArithmeticException()
            value = if (op == '*') value * next else value / next
        }
        return value
    }
    private fun factor(): Double {
        if (pos >= text.length) throw IllegalArgumentException()
        if (text[pos] == '+') { pos++; return factor() }
        if (text[pos] == '-') { pos++; return -factor() }
        if (text[pos] == '(') {
            pos++
            val value = expression()
            if (pos >= text.length || text[pos++] != ')') throw IllegalArgumentException()
            return value
        }
        val start = pos
        while (pos < text.length && (text[pos].isDigit() || text[pos] == '.')) pos++
        if (start == pos) throw IllegalArgumentException()
        return text.substring(start, pos).toDouble()
    }
}
