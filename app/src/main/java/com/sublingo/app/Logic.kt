package com.sublingo.app

data class Line(val start: Double, val duration: Double, val text: String)

fun videoId(input: String): String? =
    Regex("(?:v=|youtu\\.be/|shorts/|live/|embed/|^)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])")
        .find(input.trim())?.groupValues?.get(1)

fun stamp(sec: Double): String {
    val ms = Math.round(sec * 1000)
    return "%02d:%02d:%02d,%03d".format(java.util.Locale.US, ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, ms % 1000)
}

fun toSrt(lines: List<Line>): String = lines.mapIndexed { i, l ->
    "${i + 1}\n${stamp(l.start)} --> ${stamp(l.start + l.duration)}\n${l.text}\n"
}.joinToString("\n")

// ---------- Study tools (offline, key sentences and key words) ----------

private val stopWords = ("the a an and or but if so of to in on at for with from by is are was were be been am it its this that these those " +
    "i you he she we they them his her our your their my me us as not no yes do does did have has had will would can could should " +
    "just like about into out up down over then than there here what which who when where how why all some any more most very " +
    "also because going gonna get got know really one two thing things right okay well now let lets dont thats youre were im " +
    "اور کہ کی کا کے میں ہے ہیں سے کو پر یہ وہ تو بھی نے ایک لیے آپ ہم " +
    "और कि की का के में है हैं से को पर यह वह तो भी ने एक लिए आप हम").split(" ").toSet()

private fun words(text: String): List<String> =
    Regex("[\\p{L}\\p{M}\\p{N}']+").findAll(text.lowercase()).map { it.value.replace("'", "") }.toList()

private fun important(text: String) = words(text).filter { it.length > 2 && it !in stopWords }

fun sentences(text: String): List<String> {
    val clean = text.replace(Regex("\\[[^\\]]*]"), " ").replace(Regex("\\s+"), " ").trim()
    return clean.split(Regex("(?<=[.!?۔؟।])\\s+")).flatMap { s ->
        // auto captions often have no punctuation, so cut long runs into pieces
        val w = s.split(" ")
        if (w.size > 40) w.chunked(22).map { it.joinToString(" ") } else listOf(s)
    }.filter { it.split(" ").size >= 4 }
}

fun keywords(text: String, count: Int): List<String> =
    important(text).groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(count).map { it.key }

private fun best(all: List<String>, count: Int): List<String> {
    val freq = important(all.joinToString(" ")).groupingBy { it }.eachCount()
    return all.indices.sortedByDescending { i ->
        val w = important(all[i])
        if (w.isEmpty()) 0.0 else w.sumOf { freq[it] ?: 0 } / Math.sqrt(w.size.toDouble())
    }.take(count).sorted().map { all[it] }
}

fun summary(text: String): String {
    val all = sentences(text)
    if (all.isEmpty()) return "Text is too short."
    return best(all, (all.size / 6).coerceIn(3, 10)).joinToString(" ")
}

fun notes(text: String): String {
    val all = sentences(text)
    if (all.isEmpty()) return "Text is too short."
    val points = best(all, (all.size / 3).coerceIn(5, 18))
    return "KEY TERMS\n" + keywords(text, 8).joinToString(", ") +
        "\n\nMAIN POINTS\n" + points.joinToString("\n") { "• $it" }
}

fun questions(text: String): String {
    val all = sentences(text)
    val keys = keywords(text, 15)
    if (all.isEmpty() || keys.isEmpty()) return "Text is too short."
    val used = mutableSetOf<String>()
    val blanks = mutableListOf<Pair<String, String>>()
    for (s in best(all, 20)) {
        val key = keys.firstOrNull { it !in used && it in words(s) } ?: continue
        val gap = s.replaceFirst(Regex("(?<![\\p{L}\\p{M}])${Regex.escape(key)}(?![\\p{L}\\p{M}])", RegexOption.IGNORE_CASE), "_____")
        if (gap == s) continue
        used.add(key)
        blanks.add(gap to key)
        if (blanks.size == 6) break
    }
    return "FILL IN THE BLANKS\n" +
        blanks.mapIndexed { i, q -> "${i + 1}. ${q.first}" }.joinToString("\n\n") +
        "\n\nDISCUSSION QUESTIONS\n" +
        keys.take(5).mapIndexed { i, k -> "${i + 1}. What does the text say about \"$k\"? Explain." }.joinToString("\n") +
        "\n\nANSWERS (blanks)\n" + blanks.mapIndexed { i, q -> "${i + 1}. ${q.second}" }.joinToString("\n")
}

// ---------- Import: reads SRT / VTT, or plain text (times are then estimated) ----------

private val timeLine = Regex("(?:(\\d+):)?(\\d{1,2}):(\\d{2})[,.](\\d{1,3})\\s*-->\\s*(?:(\\d+):)?(\\d{1,2}):(\\d{2})[,.](\\d{1,3})")

fun parseSubtitles(input: String): List<Line> {
    val text = input.replace("\r", "").removePrefix("\uFEFF")
    val timed = text.split(Regex("\n\\s*\n")).mapNotNull { block ->
        val rows = block.split("\n")
        val at = rows.indexOfFirst { timeLine.containsMatchIn(it) }
        if (at < 0) return@mapNotNull null
        val g = timeLine.find(rows[at])!!.groupValues
        fun time(i: Int) = (g[i].toLongOrNull() ?: 0L) * 3600 + g[i + 1].toLong() * 60 + g[i + 2].toLong() +
            g[i + 3].padEnd(3, '0').toLong() / 1000.0
        val words = rows.drop(at + 1).joinToString(" ") { it.replace(Regex("<[^>]*>"), "").trim() }.trim()
        if (words.isEmpty()) null else Line(time(1), time(5) - time(1), words)
    }
    if (timed.isNotEmpty()) return timed
    return text.split("\n").map { it.trim() }.filter { it.isNotEmpty() }
        .mapIndexed { i, s -> Line(i * 3.0, 3.0, s) }
}

fun toText(lines: List<Line>): String = lines.joinToString("\n") { it.text }
