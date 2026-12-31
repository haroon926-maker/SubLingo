package com.sublingo.app

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Navy = Color(0xFF101B3D)
private val Blue = Color(0xFF4568F5)
private val Pale = Color(0xFFF4F6FC)
private val Header = Brush.verticalGradient(listOf(Navy, Color(0xFF263E83)))

private val languages = linkedMapOf(
    "Urdu" to "ur", "English" to "en", "Hindi" to "hi", "Arabic" to "ar", "French" to "fr",
    "Spanish" to "es", "German" to "de", "Turkish" to "tr", "Chinese" to "zh-CN", "Japanese" to "ja")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Blue, background = Pale)) {
                var splash by remember { mutableStateOf(true) }
                LaunchedEffect(Unit) { delay(2000); splash = false }
                Crossfade(splash, label = "splash") { if (it) Splash() else App() }
            }
        }
    }
}

@Composable
private fun Splash() {
    val scale = remember { Animatable(0.3f) }
    val fade = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        scale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    LaunchedEffect(Unit) { delay(400); fade.animateTo(1f, tween(700)) }
    Column(Modifier.fillMaxSize().background(Header), Arrangement.Center, Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.ic_foreground), null,
            Modifier.size(180.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value })
        Column(Modifier.graphicsLayer { alpha = fade.value }, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("SubLingo", color = Color.White, fontSize = 36.sp, fontWeight = FontWeight.Bold)
            Text("Watch • Translate • Study", color = Color(0xFFD6DDFB), fontSize = 14.sp)
        }
    }
}

@Composable
private fun Box1(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = Navy)
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LanguagePicker(value: String, onPick: (String) -> Unit, label: String = "Translate to", options: List<String> = languages.keys.toList()) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(value, {}, readOnly = true, label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            modifier = Modifier.menuAnchor().fillMaxWidth(), shape = RoundedCornerShape(12.dp))
        ExposedDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { DropdownMenuItem(text = { Text(it) }, onClick = { onPick(it); open = false }) }
        }
    }
}

@Composable
private fun App() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var url by remember { mutableStateOf("") }
    var language by remember { mutableStateOf("Urdu") }
    var from by remember { mutableStateOf("Auto detect") }
    var pasted by remember { mutableStateOf("") }
    val prefs = remember { context.getSharedPreferences("settings", 0) }
    var apiKey by remember { mutableStateOf(prefs.getString("key", "") ?: "") }
    var lines by remember { mutableStateOf(listOf<Line>()) }
    var aiKey by remember { mutableStateOf(prefs.getString("groq", "") ?: "") }
    var video by remember { mutableStateOf<Video?>(null) }
    var translated by remember { mutableStateOf<List<Line>?>(null) }
    var studyText by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Paste a YouTube link to get started.") }
    var pending by remember { mutableStateOf("") }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        if (uri != null) status = runCatching {
            context.contentResolver.openOutputStream(uri)!!.use { it.write(pending.toByteArray()) }
            "File saved."
        }.getOrElse { "Could not save: ${it.message}" }
    }
    fun save(name: String, content: String) { pending = content; saver.launch(name) }

    // runs network work in the background and shows errors in the status bar
    fun work(message: String, block: suspend () -> Unit) {
        busy = true; status = message
        scope.launch {
            try { block() }
            catch (e: java.io.IOException) { status = "No internet connection. Please try again." }
            catch (e: Exception) { status = e.message ?: "Something went wrong." }
            busy = false
        }
    }

    fun use(newLines: List<Line>) {
        lines = newLines; translated = null; result = ""
        studyText = newLines.joinToString(" ") { it.text }
    }

    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) status = runCatching {
            use(parseSubtitles(context.contentResolver.openInputStream(uri)!!.use { it.bufferedReader().readText() }))
            "File loaded: ${lines.size} lines."
        }.getOrElse { "Could not open the file: ${it.message}" }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            video = null; use(emptyList())
            work("AI is listening to your video...") {
                use(withContext(Dispatchers.IO) { aiCaptions(context, uri, aiKey.trim()) })
                status = if (lines.isEmpty()) "No speech found." else "AI captions ready: ${lines.size} lines."
            }
        }
    }

    fun find() {
        val id = videoId(url)
        if (id == null) { status = "Please enter a valid YouTube link."; return }
        video = null; use(emptyList())
        work("Finding video...") {
            val v = withContext(Dispatchers.IO) { findVideo(id, apiKey.trim()) }
            video = v
            use(v.lines)
            status = if (v.lines.isEmpty()) "Video found, but captions could not be fetched. Use an API key, import an SRT file or paste the text below."
                     else "Video found: ${v.lines.size} caption lines (${v.language})."
        }
    }

    fun translate() {
        val source = lines
        if (source.isEmpty()) return
        work("Translating...") {
            val out = withContext(Dispatchers.IO) {
                translateLines(source.map { it.text }, languages[from] ?: "auto", languages.getValue(language)) { status = "Translating... $it%" }
            }
            translated = source.mapIndexed { i, l -> l.copy(text = out[i]) }
            status = "Translated to $language."
        }
    }

    Scaffold(
        containerColor = Pale,
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Default.ClosedCaption, null) }, label = { Text("Subtitles") })
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Default.School, null) }, label = { Text("Study") })
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
            Column(Modifier.fillMaxWidth().background(Header).padding(22.dp)) {
                Text(if (tab == 0) "SubLingo" else "Study", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                Text(if (tab == 0) "Understand every video." else "Notes, summary and questions from your text.",
                    color = Color(0xFFD6DDFB), fontSize = 14.sp)
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(status, color = Navy, fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().background(Color(0xFFE9EEFF)).padding(horizontal = 18.dp, vertical = 10.dp))
            key(tab) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (tab == 0) {
                        Box1("AI captions from your video (free)") {
                            OutlinedTextField(aiKey, { aiKey = it; prefs.edit().putString("groq", it).apply() }, Modifier.fillMaxWidth(),
                                label = { Text("Free Groq API key (console.groq.com)") }, singleLine = true)
                            Button({ picker.launch(arrayOf("video/*", "audio/*")) }, Modifier.fillMaxWidth(),
                                enabled = aiKey.isNotBlank() && !busy) { Text("Choose video and generate captions") }
                        }
                        Box1("Video link") {
                            OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), placeholder = { Text("Paste YouTube URL") },
                                leadingIcon = { Icon(Icons.Default.Link, null) }, shape = RoundedCornerShape(14.dp), singleLine = true)
                            Button({ find() }, Modifier.fillMaxWidth(), enabled = !busy) { Text("Find video") }
                            video?.let { v ->
                                v.thumbnail?.let {
                                    Image(it.asImageBitmap(), null, Modifier.fillMaxWidth().aspectRatio(16f / 9f), contentScale = ContentScale.Crop)
                                }
                                Text(v.title, fontWeight = FontWeight.Bold, color = Navy)
                                Text(v.channel, color = Color.Gray, fontSize = 12.sp)
                            }
                        }
                        Box1("Subtitle language") {
                            LanguagePicker(from, { from = it; translated = null }, "From", listOf("Auto detect") + languages.keys)
                            LanguagePicker(language, { language = it; translated = null })
                            val ready = lines.isNotEmpty()
                            Button({ translate() }, Modifier.fillMaxWidth(), enabled = ready && !busy) {
                                Icon(Icons.Default.Translate, null); Spacer(Modifier.width(8.dp)); Text("Translate subtitles")
                            }
                            OutlinedButton({ save("original.srt", toSrt(lines)) }, Modifier.fillMaxWidth(), enabled = ready) {
                                Icon(Icons.Default.Download, null); Spacer(Modifier.width(8.dp)); Text("Download original captions")
                            }
                            OutlinedButton({ save("translated.srt", toSrt(translated.orEmpty())) }, Modifier.fillMaxWidth(), enabled = translated != null) {
                                Icon(Icons.Default.Download, null); Spacer(Modifier.width(8.dp)); Text("Download translated captions")
                            }
                            OutlinedButton({ save("subtitles.txt", toText(translated ?: lines)) }, Modifier.fillMaxWidth(), enabled = ready) {
                                Text("Export as text (TXT)")
                            }
                            OutlinedButton({ tab = 1 }, Modifier.fillMaxWidth()) {
                                Icon(Icons.Default.School, null); Spacer(Modifier.width(8.dp)); Text("Study")
                            }
                        }
                        Box1("Add subtitles yourself") {
                            OutlinedButton({ opener.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) { Text("Import SRT / TXT file") }
                            OutlinedTextField(pasted, { pasted = it }, Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 180.dp),
                                placeholder = { Text("Or paste transcript text here") })
                            Button({ use(parseSubtitles(pasted)); status = "${lines.size} lines added." },
                                Modifier.fillMaxWidth(), enabled = pasted.isNotBlank() && !busy) { Text("Use this text") }
                            OutlinedTextField(apiKey, { apiKey = it; prefs.edit().putString("key", it).apply() }, Modifier.fillMaxWidth(),
                                label = { Text("getyoutubetext.com API key (optional)") }, singleLine = true)
                        }
                        if (lines.isNotEmpty()) Box1("Preview") {
                            (translated ?: lines).take(40).forEach { Text("${stamp(it.start).take(8)}  ${it.text}", fontSize = 14.sp) }
                        }
                    } else {
                        Box1("Your text") {
                            OutlinedTextField(studyText, { studyText = it; result = "" },
                                Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 220.dp),
                                placeholder = { Text("Find a video first, or paste any text here") })
                            val ready = studyText.isNotBlank() && !busy
                            fun make(tool: (String) -> String) = work("Preparing...") {
                                result = withContext(Dispatchers.Default) { tool(studyText) }
                                status = "Ready."
                            }
                            Button({ make(::notes) }, Modifier.fillMaxWidth(), enabled = ready) { Text("Create notes") }
                            Button({ make(::summary) }, Modifier.fillMaxWidth(), enabled = ready) { Text("Create summary") }
                            Button({ make(::questions) }, Modifier.fillMaxWidth(), enabled = ready) { Text("Explore questions") }
                        }
                        if (result.isNotEmpty()) Box1("Result") {
                            SelectionContainer { Text(result, fontSize = 14.sp, lineHeight = 21.sp) }
                            LanguagePicker(language) { language = it; translated = null }
                            OutlinedButton({
                                work("Translating...") {
                                    result = withContext(Dispatchers.IO) {
                                        translateLines(result.split("\n"), "auto", languages.getValue(language)) {}.joinToString("\n")
                                    }
                                    status = "Translated to $language."
                                }
                            }, Modifier.fillMaxWidth(), enabled = !busy) { Text("Translate result") }
                            OutlinedButton({ save("study.txt", result) }, Modifier.fillMaxWidth()) { Text("Save as text file") }
                        }
                    }
                }
            }
        }
    }
}
