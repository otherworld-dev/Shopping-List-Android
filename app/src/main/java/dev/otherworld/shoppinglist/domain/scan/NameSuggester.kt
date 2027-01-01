package dev.otherworld.shoppinglist.domain.scan

import dev.otherworld.shoppinglist.domain.text.SmartInput
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Names a scanned line might have meant: handwriting is often read a letter or two out ("Bege
 * Cheese"). [known] is the user's own names, in the order to prefer them, and [corrections] what
 * they've changed misread ones to before, newest first.
 */
class NameSuggester(
    known: List<String>,
    corrections: List<Correction>,
    private val smartInput: SmartInput,
) {
    private val names: Map<String, String> = LinkedHashMap<String, String>().apply {
        (corrections.map { it.meant } + known).forEach { name ->
            smartInput.scanKey(name).takeIf { it.length >= MIN_LENGTH }?.let { putIfAbsent(it, withoutNote(name)) }
        }
    }
    private val corrected: List<Pair<String, String>> = corrections.map { smartInput.scanKey(it.read) to it.meant }

    fun suggest(line: String): ScannedLine {
        withoutPlus(line)?.let { plain -> return ScannedLine(line, suggest(plain).suggestions.map { "+$it" }) }
        val amended = fixAmount(line)
        val parsed = smartInput.parseIngredient(amended ?: line)
        val read = smartInput.scanKey(parsed.name)
        val meant = when {
            read.isEmpty() -> emptyList()
            // A name they do use, or one too short to guess at: only if they've changed it before.
            read.length < MIN_LENGTH || read in names -> corrected.filter { it.first == read }.map { it.second }
            // It's seldom misread quite the same way twice, so near an earlier misreading will do.
            else -> closest(read, corrected) + closest(read, names.toList())
        }
        val suggestions = meant
            .map { asWritten(parsed, it) }
            .take(MAX_SUGGESTIONS)
            // The amount may be all that's wrong with it.
            .plus(listOfNotNull(amended))
            // One that only differs in its punctuation or capitals is no better.
            .distinctBy(::lettersOf)
            .filterNot { lettersOf(it) == lettersOf(line) }
        return ScannedLine(line, suggestions)
    }

    /** What goes with the keys of [options] that are near [read], nearest first. */
    private fun closest(read: String, options: List<Pair<String, String>>): List<String> {
        val allowed = max(1, (read.length * MAX_WRONG).toInt())
        return options
            // One letter makes another word of a short name ("meal", "veal"), so its first has to match.
            .filter { (key, _) -> key.isNotEmpty() && (read.length > SHORT || key[0] == read[0]) }
            .mapNotNull { (key, name) -> distance(read, key, allowed)?.let { it to name } }
            .sortedBy { it.first }
            .map { it.second }
    }

    /**
     * The runs of [rows] that together are a name of several words. Where a line was broken makes
     * no difference, as it's seldom in the same place twice.
     */
    fun joins(rows: List<ScanRow>): List<JoinOffer> {
        val options = (corrected + names.toList()).filter { ' ' in it.first }.map { (key, name) -> key.replace(" ", "") to name }
        val found = rows.indices.flatMap { start ->
            (2..MAX_JOINED).mapNotNull { count -> rows.drop(start).take(count).takeIf { it.size == count }?.let { joinOf(it, options) } }
        }
        // The nearest first, and no line in two of them.
        val used = mutableSetOf<Int>()
        return found.sortedBy { it.second }.map { it.first }.filter { offer ->
            offer.rows.none { it.id in used }.also { free -> if (free) offer.rows.mapTo(used) { it.id } }
        }
    }

    /** What [run] is as one, and how far out its letters are, or null when it's nothing known. */
    private fun joinOf(run: List<ScanRow>, options: List<Pair<String, String>>): Pair<JoinOffer, Double>? {
        // Each is an item by itself.
        if (run.any { it.text.isBlank() } || run.all { keyOf(it.text) in names }) return null
        val whole = run.joinToString(" ") { it.text.trim() }
        val plain = withoutPlus(whole)
        val text = plain ?: whole
        val amended = fixAmount(text) ?: text
        val read = keyOf(amended).replace(" ", "")
        if (read.length <= SHORT) return null
        val allowed = (read.length * MAX_WRONG).toInt()
        val (out, key, name) = options.mapNotNull { (key, name) -> distance(read, key, allowed)?.let { Triple(it, key, name) } }
            .minByOrNull { it.first } ?: return null
        // It has to need the lines at both ends, or one's only been tacked on.
        val without = listOf(run.drop(1), run.dropLast(1)).map { rest ->
            val letters = keyOf(rest.joinToString(" ") { it.text }).replace(" ", "")
            distance(letters, key, maxOf(letters.length, key.length)) ?: 0
        }
        if (without.any { it <= out }) return null
        val parsed = smartInput.parseIngredient(amended)
        return JoinOffer(run, (if (plain == null) "" else "+") + asWritten(parsed, name)) to out.toDouble() / read.length
    }

    private fun keyOf(line: String) = smartInput.scanKey(smartInput.parseIngredient(withoutPlus(line) ?: line).name)

    /** [name] with the amount and note of the line it's for, as the app writes a name it adds; area keywords are in lower case. */
    private fun asWritten(line: SmartInput.ParsedIngredient, name: String): String =
        listOfNotNull(line.quantity, name.replaceFirstChar(Char::uppercaseChar), noteOf(line.name)).joinToString(" ")

    private fun lettersOf(name: String) = name.lowercase().filter(Char::isLetterOrDigit)

    private companion object {
        const val MIN_LENGTH = 4
        const val SHORT = 5
        const val MAX_WRONG = 0.25
        const val MAX_SUGGESTIONS = 3
        const val MAX_JOINED = 4
    }
}

/** How many letters to add, drop or change to get from [a] to [b], or null when over [limit]. */
internal fun distance(a: String, b: String, limit: Int): Int? {
    if (abs(a.length - b.length) > limit) return null
    var previous = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val row = IntArray(b.length + 1)
        row[0] = i
        for (j in 1..b.length) {
            val change = previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
            row[j] = min(change, min(previous[j], row[j - 1]) + 1)
        }
        if (row.min() > limit) return null
        previous = row
    }
    return previous[b.length].takeIf { it <= limit }
}
