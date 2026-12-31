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

private fun request(url: String, body: String? = null, type: String = "application/json", key: String = ""): String {
    val c = URL(url).openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 20000
        c.readTimeout = 30000
        c.setRequestProperty("User-Agent", AGENT)
        if (key.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer $key")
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

private fun thumbnail(id: String): Bitmap? = runCatching {
    URL("https://i.ytimg.com/vi/$id/hqdefault.jpg").openStream().use { BitmapFactory.decodeStream(it) }
}.getOrNull()

// Optional: getyoutubetext.com API with the user's own key
private fun fromService(id: String, key: String): Video {
    val data = JSONObject(request("https://getyoutubetext.com/v1/transcript?url=$id", key = key))
    val rows = data.optJSONArray("segments") ?: JSONArray()
    val lines = (0 until rows.length()).map {
        val s = rows.getJSONObject(it)
        Line(s.optDouble("start"), s.optDouble("duration"), s.optString("text").replace('\n', ' '))
    }
    return Video(data.optString("title", id), data.optString("author"), data.optString("language"), lines, thumbnail(id))
}

// Title and picture from YouTube's public oEmbed service, without captions
private fun basicInfo(id: String): Video {
    val data = JSONObject(request("https://www.youtube.com/oembed?format=json&url=https://youtu.be/$id"))
    return Video(data.optString("title", id), data.optString("author_name"), "", emptyList(), thumbnail(id))
}

// Blocking calls: run on Dispatchers.IO
fun findVideo(id: String, key: String): Video =
    if (key.isNotEmpty()) fromService(id, key)
    else runCatching { directVideo(id) }.getOrElse { basicInfo(id) }

private fun directVideo(id: String): Video {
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
    return Video(details.optString("title", id), details.optString("author"), language, lines, thumbnail(id))
}

private fun translateRaw(text: String, source: String, target: String): String {
    val answer = request(
        "https://translate.googleapis.com/translate_a/single?client=gtx&sl=$source&tl=$target&dt=t",
        "q=" + URLEncoder.encode(text, "UTF-8"), "application/x-www-form-urlencoded")
    val parts = JSONArray(answer).getJSONArray(0)
    return (0 until parts.length()).joinToString("") { parts.getJSONArray(it).optString(0) }
}

// Translates many lines in small batches and keeps one output per input line
fun translateLines(lines: List<String>, source: String, target: String, progress: (Int) -> Unit): List<String> {
    val result = mutableListOf<String>()
    var i = 0
    while (i < lines.size) {
        val batch = mutableListOf<String>()
        var size = 0
        while (i < lines.size && (batch.isEmpty() || size + lines[i].length < 1500)) {
            size += lines[i].length + 1
            batch.add(lines[i++])
        }
        val out = translateRaw(batch.joinToString("\n"), source, target).trimEnd('\n').split("\n")
        result.addAll(if (out.size == batch.size) out else batch.map { if (it.isBlank()) it else translateRaw(it, source, target) })
        progress(result.size * 100 / lines.size)
    }
    return result
}
