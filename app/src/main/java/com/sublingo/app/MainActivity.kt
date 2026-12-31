package com.sublingo.app

import android.content.ContentValues
import android.content.Context
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val Navy = Color(0xFF101B3D)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF6F8CFF), background = Navy)) {
                var splash by remember { mutableStateOf(true) }
                LaunchedEffect(Unit) { delay(1800); splash = false }
                Surface(Modifier.fillMaxSize(), color = Navy) {
                    Crossfade(splash, label = "splash") { if (it) Splash() else Downloader() }
                }
            }
        }
    }
}

@Composable
private fun Splash() {
    val scale = remember { Animatable(0.3f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow)) }
    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.ic_foreground), null,
            Modifier.size(180.dp).graphicsLayer { scaleX = scale.value; scaleY = scale.value })
        Text("Video Saver", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
    }
}

// Downloads with yt-dlp, then moves the file into the phone's Downloads folder
private fun download(context: Context, link: String, progress: (Float) -> Unit): String {
    val folder = File(context.cacheDir, "video").apply { deleteRecursively(); mkdirs() }
    try {
        val request = YoutubeDLRequest(link)
        request.addOption("-f", "bv*+ba/b")
        request.addOption("--merge-output-format", "mp4/mkv")
        request.addOption("--no-playlist")
        request.addOption("--restrict-filenames")
        request.addOption("-o", folder.absolutePath + "/%(title).60B.%(ext)s")
        YoutubeDL.getInstance().execute(request, "download") { percent, _, _ -> progress(percent) }
        val file = folder.listFiles()?.maxByOrNull { it.length() } ?: throw Exception("No file was downloaded.")
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, file.name)
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val target = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw Exception("Could not create the file in Downloads.")
        context.contentResolver.openOutputStream(target)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
        return file.name
    } finally {
        folder.deleteRecursively()
    }
}

@Composable
private fun Downloader() {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("Getting ready...") }
    var percent by remember { mutableStateOf(0f) }
    var ready by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(true) }

    fun work(block: suspend () -> Unit) {
        busy = true
        scope.launch {
            try { block() }
            catch (e: Exception) { status = e.message?.takeLast(300) ?: "Something went wrong." }
            busy = false
        }
    }

    LaunchedEffect(Unit) {
        work {
            withContext(Dispatchers.IO) {
                YoutubeDL.getInstance().init(context)
                FFmpeg.getInstance().init(context)
            }
            ready = true
            status = "Paste a video link."
        }
    }

    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Video Saver", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Download videos in the best available quality.", color = Color(0xFFD6DDFB))
        OutlinedTextField(link, { link = it }, Modifier.fillMaxWidth(), label = { Text("Video link") }, singleLine = true)
        Button({
            percent = 0f
            status = "Downloading..."
            work {
                val name = withContext(Dispatchers.IO) { download(context, link.trim()) { percent = it } }
                status = "Saved in Downloads: $name"
            }
        }, Modifier.fillMaxWidth(), enabled = ready && !busy && link.startsWith("http")) { Text("Download") }
        OutlinedButton({
            status = "Updating downloader..."
            work {
                withContext(Dispatchers.IO) { YoutubeDL.getInstance().updateYoutubeDL(context) }
                status = "Downloader is up to date."
            }
        }, Modifier.fillMaxWidth(), enabled = ready && !busy) { Text("Update downloader") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (busy && percent > 0f) Text("${percent.toInt()}%", color = Color.White)
        Text(status, color = Color.White)
        Text("Only download videos that are yours or that you have permission to save.",
            color = Color.Gray, fontSize = 12.sp)
    }
}
