package dev.otherworld.shoppinglist.domain.scan

/** A line read off a photo, and the known items it might say instead, best first. */
data class ScannedLine(val text: String, val suggestions: List<String> = emptyList()) {
    /** Everything the line can be set to, as it was read first. */
    val choices: List<String> get() = listOf(text) + suggestions
}

/** An item to add, as the user has it now: [text], and the line it was [read] as unless they put it in. */
data class ScanRow(val id: Int, val text: String, val read: ScannedLine? = null) {
    /** What to offer for it. One the user has typed over is theirs now, and has none. */
    val choices: List<String>
        get() = read?.takeIf { it.suggestions.isNotEmpty() && text in it.choices }?.choices.orEmpty()

    /** For a saved state; a line has no line breaks of its own. */
    fun save(): String = (listOf(text) + read?.choices.orEmpty()).joinToString("\n")

    companion object {
        fun restore(id: Int, saved: String): ScanRow {
            val parts = saved.split('\n')
            return ScanRow(id, parts[0], parts.drop(1).takeIf { it.isNotEmpty() }?.let { ScannedLine(it[0], it.drop(1)) })
        }
    }
}

/** [rows] with the one with [id] put on the end of the one above, for an item written over several lines. */
fun joinRow(rows: List<ScanRow>, id: Int): List<ScanRow> {
    val index = rows.indexOfFirst { it.id == id }
    if (index < 1) return rows
    val above = rows[index - 1]
    val row = rows[index]
    val joined = above.copy(
        text = joinText(above.text, row.text),
        // Read as one too, so that fixing it teaches what the whole of it is.
        read = if (above.read != null && row.read != null) ScannedLine(joinText(above.read.text, row.read.text)) else above.read ?: row.read,
    )
    return rows.take(index - 1) + joined + rows.drop(index + 1)
}

private fun joinText(first: String, second: String) = "${first.trim()} ${second.trim()}".trim()

/** That [rows], one after the other, may be one item written over several lines: [name]. */
data class JoinOffer(val rows: List<ScanRow>, val name: String) {
    /** Whether they're all still there as they were when this was worked out. */
    fun fits(now: List<ScanRow>): Boolean {
        val start = now.indexOfFirst { it.id == rows.first().id }
        return start >= 0 && now.drop(start).take(rows.size) == rows
    }
}

/** [rows] with those of [offer] made into the one item it says they are. */
fun acceptJoin(rows: List<ScanRow>, offer: JoinOffer): List<ScanRow> {
    if (!offer.fits(rows)) return rows
    val joined = offer.rows.drop(1).fold(rows) { all, row -> joinRow(all, row.id) }
    return joined.map { if (it.id == offer.rows.first().id) it.copy(text = offer.name) else it }
}
