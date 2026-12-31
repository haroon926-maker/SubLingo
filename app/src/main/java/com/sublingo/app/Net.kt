package com.sublingo.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Video(val title: String, val channel: String, val language: String, val lines: List<Line>, val thumbnail: Bitmap?)

private const val AGENT = "com.google.android.youtube/20.10.38 (Linux; U; Android 11) gzip"

private fun request(url: String, body: String? = null, type: String = "application/json"): String {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 20000
        c.readTimeout = 30000
        c.setRequestProperty("User-Agent", AGENT)
        if (body != null) {
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", type)
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        if (c.responseCode !in 200..299) throw Exception("Server error ${c.responseCode}. Try again later.")
        return c.inputStream.bufferedReader().use { it.readText() }
    } finally {
        c.disconnect()
    }
}

// Blocking calls: run on Dispatchers.IO
fun findVideo(id: String): Video {
    val client = JSONObject().put("clientName", "ANDROID").put("clientVersion", "20.10.38")
    val body = JSONObject().put("context", JSONObject().put("client", client)).put("videoId", id)
    val data = JSONObject(request("https://www.youtube.com/youtubei/v1/player?prettyPrint=false", body.toString()))
    val details = data.optJSONObject("videoDetails")
    val tracks = data.optJSONObject("captions")
        ?.optJSONObject("playerCaptionsTracklistRenderer")?.optJSONArray("captionTracks")

    var language = ""
    val lines = mutableListOf<Line>()
    if (tracks != null && tracks.length() > 0) {
        val list = (0 until tracks.length()).map { tracks.getJSONObject(it) }
        val track = list.firstOrNull { it.optString("kind") != "asr" } ?: list.first()
        language = track.optString("languageCode")
        val link = track.getString("baseUrl").replace(Regex("&fmt=[^&]*"), "") + "&fmt=json3"
        val events = JSONObject(request(link)).optJSONArray("events") ?: JSONArray()
        for (i in 0 until events.length()) {
            val e = events.getJSONObject(i)
            val segs = e.optJSONArray("segs") ?: continue
            val text = (0 until segs.length()).joinToString("") { segs.getJSONObject(it).optString("utf8") }
                .replace('\n', ' ').trim()
            if (text.isNotEmpty()) lines.add(Line(e.optLong("tStartMs") / 1000.0, e.optLong("dDurationMs") / 1000.0, text))
        }
    }
    if (details == null) {
        val reason = data.optJSONObject("playabilityStatus")?.optString("reason").orEmpty()
        throw Exception(reason.ifEmpty { "Video not found." })
    }
    val thumbnail = runCatching {
        URL("https://i.ytimg.com/vi/$id/hqdefault.jpg").openStream().use { BitmapFactory.decodeStream(it) }
    }.getOrNull()
    return Video(details.optString("title", id), details.optString("author"), language, lines, thumbnail)
}

private fun translateRaw(text: String, target: String): String {
    val answer = request(
        "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$target&dt=t",
        "q=" + URLEncoder.encode(text, "UTF-8"), "application/x-www-form-urlencoded")
    val parts = JSONArray(answer).getJSONArray(0)
    return (0 until parts.length()).joinToString("") { parts.getJSONArray(it).optString(0) }
}

// Translates many lines in small batches and keeps one output per input line
fun translateLines(lines: List<String>, target: String, progress: (Int) -> Unit): List<String> {
    val result = mutableListOf<String>()
    var i = 0
    while (i < lines.size) {
        val batch = mutableListOf<String>()
        var size = 0
        while (i < lines.size && (batch.isEmpty() || size + lines[i].length < 1500)) {
            size += lines[i].length + 1
            batch.add(lines[i++])
        }
        val out = translateRaw(batch.joinToString("\n"), target).trimEnd('\n').split("\n")
        result.addAll(if (out.size == batch.size) out else batch.map { if (it.isBlank()) it else translateRaw(it, target) })
        progress(result.size * 100 / lines.size)
    }
    return result
}
