package com.sublingo.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Navy = Color(0xFF101B3D)
private val Blue = Color(0xFF4568F5)
private val Pale = Color(0xFFF4F6FC)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SubLingoScreen() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubLingoScreen() {
    var url by remember { mutableStateOf("") }
    var from by remember { mutableStateOf("Auto detect") }
    var to by remember { mutableStateOf("Urdu") }
    var expandedFrom by remember { mutableStateOf(false) }
    var expandedTo by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("Paste a YouTube link to get started.") }
    val languages = listOf("Auto detect", "English", "Urdu", "Hindi", "Arabic", "French", "Spanish", "German", "Turkish", "Chinese", "Japanese")
    val bg = Brush.verticalGradient(listOf(Color(0xFF101B3D), Color(0xFF263E83)))

    MaterialTheme(colorScheme = lightColorScheme(primary = Blue, background = Pale)) {
        Column(Modifier.fillMaxSize().background(Pale).verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().background(bg).padding(horizontal = 22.dp, vertical = 28.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(16.dp), color = Color.White.copy(alpha = .14f), modifier = Modifier.size(52.dp)) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.ClosedCaption, null, tint = Color.White, modifier = Modifier.size(30.dp)) }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("SubLingo", color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                        Text("YouTube subtitles • Translation", color = Color(0xFFD6DDFB), fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(25.dp))
                Text("Understand every video.", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(7.dp))
                Text("Get original captions and translate them into your language.", color = Color(0xFFE0E6FF), fontSize = 14.sp)
            }
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Video link", fontWeight = FontWeight.Bold, color = Navy)
                        OutlinedTextField(value = url, onValueChange = { url = it }, modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Paste YouTube URL") }, leadingIcon = { Icon(Icons.Default.Link, null) },
                            shape = RoundedCornerShape(14.dp), singleLine = true)
                        Button(onClick = { status = if (url.contains("youtu")) "Link received. Connect the backend to fetch video details." else "Please enter a valid YouTube link." },
                            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                            Text("Find video")
                        }
                        Text("Video preview will appear here after the online service responds.", color = Color.Gray, fontSize = 12.sp)
                    }
                }
                Card(shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Subtitle language", fontWeight = FontWeight.Bold, color = Navy)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("FROM", fontSize = 10.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                                ExposedDropdownMenuBox(expanded = expandedFrom, onExpandedChange = { expandedFrom = !expandedFrom }) {
                                    OutlinedTextField(from, { }, readOnly = true, modifier = Modifier.menuAnchor().fillMaxWidth(), shape = RoundedCornerShape(12.dp))
                                    ExposedDropdownMenu(expanded = expandedFrom, onDismissRequest = { expandedFrom = false }) {
                                        languages.forEach { DropdownMenuItem(text = { Text(it) }, onClick = { from = it; expandedFrom = false }) }
                                    }
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                Text("TO", fontSize = 10.sp, color = Color.Gray, fontWeight = FontWeight.Bold)
                                ExposedDropdownMenuBox(expanded = expandedTo, onExpandedChange = { expandedTo = !expandedTo }) {
                                    OutlinedTextField(to, { }, readOnly = true, modifier = Modifier.menuAnchor().fillMaxWidth(), shape = RoundedCornerShape(12.dp))
                                    ExposedDropdownMenu(expanded = expandedTo, onDismissRequest = { expandedTo = false }) {
                                        languages.filter { it != "Auto detect" }.forEach { DropdownMenuItem(text = { Text(it) }, onClick = { to = it; expandedTo = false }) }
                                    }
                                }
                            }
                        }
                        Button(onClick = { status = "Translation requires the hosted backend to be configured." },
                            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Default.Translate, null); Spacer(Modifier.width(8.dp)); Text("Translate subtitles")
                        }
                        OutlinedButton(onClick = { status = "Original subtitle download will be available when transcript fetching is connected." },
                            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Default.Download, null); Spacer(Modifier.width(8.dp)); Text("Download original subtitles")
                        }
                    }
                }
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFE9EEFF)), shape = RoundedCornerShape(16.dp)) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.ClosedCaption, null, tint = Blue)
                        Spacer(Modifier.width(10.dp))
                        Text(status, color = Navy, fontSize = 13.sp)
                    }
                }
                Text("SubLingo • Online subtitle workspace", color = Color.Gray, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 18.dp))
            }
        }
    }
}
