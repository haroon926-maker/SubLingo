package com.sublingo.app

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer

// AI captions: speech in a video/audio file -> timed lines (Whisper on Groq's free tier)
private const val LIMIT = 25L * 1024 * 1024

// Copies only the AAC audio track, so a big video becomes a small upload
private fun extractAudio(context: Context, uri: Uri, out: File): Boolean {
    val source = MediaExtractor()
    try {
        source.setDataSource(context, uri, null)
        val track = (0 until source.trackCount).firstOrNull {
            source.getTrackFormat(it).getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm"
        } ?: return false
        source.selectTrack(track)
        val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        try {
            val target = muxer.addTrack(source.getTrackFormat(track))
            muxer.start()
            val buffer = ByteBuffer.allocate(1024 * 1024)
            val info = MediaCodec.BufferInfo()
            while (true) {
                val size = source.readSampleData(buffer, 0)
                if (size < 0) break
                val flags = if (source.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                info.set(0, size, source.sampleTime, flags)
                muxer.writeSampleData(target, buffer, info)
                source.advance()
            }
            muxer.stop()
        } finally {
            muxer.release()
        }
        return true
    } finally {
        source.release()
    }
}

// Blocking: run on Dispatchers.IO
fun aiCaptions(context: Context, uri: Uri, key: String): List<Line> {
    val audio = File(context.cacheDir, "audio.m4a")
    try {
        var name = "audio.m4a"
        if (!runCatching { extractAudio(context, uri, audio) }.getOrDefault(false)) {
            // no AAC track (mp3, wav, webm...): send the file as it is
            val type = context.contentResolver.getType(uri).orEmpty()
            val ext = when {
                "mpeg" in type -> "mp3"
                "wav" in type -> "wav"
                "ogg" in type -> "ogg"
                "webm" in type -> "webm"
                "flac" in type -> "flac"
                else -> "mp4"
            }
            name = "audio.$ext"
            context.contentResolver.openInputStream(uri)!!.use { input -> audio.outputStream().use { input.copyTo(it) } }
        }
        if (audio.length() > LIMIT) throw Exception("Audio is over 25 MB. Use a shorter video (about 20 minutes).")
        return upload(audio, name, key)
    } finally {
        audio.delete()
    }
}

private fun upload(file: File, name: String, key: String): List<Line> {
    val edge = "----sublingo${System.currentTimeMillis()}"
    val c = URL("https://api.groq.com/openai/v1/audio/transcriptions").openConnection() as HttpURLConnection
    try {
        c.connectTimeout = 30000
        c.readTimeout = 180000
        c.requestMethod = "POST"
        c.doOutput = true
        c.setChunkedStreamingMode(0)
        c.setRequestProperty("Authorization", "Bearer $key")
        c.setRequestProperty("Content-Type", "multipart/form-data; boundary=$edge")
        c.outputStream.use { out ->
            fun text(s: String) = out.write(s.toByteArray())
            fun field(n: String, v: String) = text("--$edge\r\nContent-Disposition: form-data; name=\"$n\"\r\n\r\n$v\r\n")
            field("model", "whisper-large-v3-turbo")
            field("response_format", "verbose_json")
            text("--$edge\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$name\"\r\nContent-Type: application/octet-stream\r\n\r\n")
            file.inputStream().use { it.copyTo(out) }
            text("\r\n--$edge--\r\n")
        }
        val code = c.responseCode
        if (code == 401) throw Exception("Wrong Groq API key.")
        if (code == 429) throw Exception("Free limit reached. Try again later.")
        if (code !in 200..299) throw Exception("AI service error $code.")
        val rows = JSONObject(c.inputStream.bufferedReader().use { it.readText() }).getJSONArray("segments")
        return (0 until rows.length()).map {
            val s = rows.getJSONObject(it)
            val start = s.optDouble("start")
            Line(start, s.optDouble("end") - start, s.optString("text").trim())
        }.filter { it.text.isNotEmpty() }
    } finally {
        c.disconnect()
    }
}
