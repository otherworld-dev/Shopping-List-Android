package dev.otherworld.shoppinglist.domain.scan

/*
 * Amounts are misread in ways of their own: "1kg" as "lka", "500g" as "5OOq". They're too short to
 * compare like names, but there's little else that a handful of letters can stand for.
 */

/** Digits, and the letters that look like them. */
private const val DIGIT = "[0-9lI|iJj!OoSsBZz]"

/** A weight or volume at either end of the line, or a single one that was read as a letter. */
private val MEASURED = Regex("(?<!\\S)($DIGIT{1,4})\\s?([kK][gGaAqQoO9eEcCyYsS8]|[mM][lLI1|]|[gGqQ])(?!\\S)")
private val ROUND = Regex("[lI|iJj!]O*")
private val JOINED_NINE = Regex("(?<!\\S)([1-9]00)9(?!\\S)")
private val LONE_ONE = Regex("^[lI|iJj!]\\s+(?=\\S)")

private val PLUS_FIRST = Regex("^\\s*[+＋]\\s*(?=\\d)")
private val PLUS_LAST = Regex("^\\s*(\\S.*?[^\\d\\s])\\s*[+＋]\\s*(\\d\\S*)\\s*$")

/**
 * [line] as a plain amount and name when it asks for that many more ("+4 Milk", "Milk +4"), or
 * null when it doesn't. Any other amount on a scanned list is how many are wanted in all.
 */
fun withoutPlus(line: String): String? =
    PLUS_FIRST.find(line)?.let { line.substring(it.range.last + 1).trim() }
        ?: PLUS_LAST.find(line)?.let { "${it.groupValues[2]} ${it.groupValues[1]}" }

/** [line] with its amount as it was probably written, or null when nothing about it looks misread. */
fun fixAmount(line: String): String? {
    val fixed = MEASURED.findAll(line).firstNotNullOfOrNull { match -> measured(line, match) }
        ?: JOINED_NINE.find(line)?.takeIf { atEnd(line, it) }?.let { line.replaceRange(it.range, "${it.groupValues[1]}g") }
        ?: line.replaceFirst(LONE_ONE, "1 ")
    return fixed.takeIf { it != line }
}

private fun measured(line: String, match: MatchResult): String? {
    if (!atEnd(line, match)) return null
    val (digits, letters) = match.destructured
    val unit = when (letters.first().lowercaseChar()) {
        'k' -> "kg"
        'm' -> "ml"
        else -> "g"
    }
    // With no digit in it to go by, only a 1, 10 or 100: "log", "joke" and "like" are words, and
    // in capitals "JOKE" would pass for a 10.
    if (digits.none(Char::isDigit) && (unit == "g" || !ROUND.matches(digits) || match.value == "JOKE")) return null
    val number = digits.map(::digitFor).joinToString("")
    if (number.startsWith("0")) return null
    // Right as it is, but for a space or a capital.
    if (number == digits && letters.equals(unit, ignoreCase = true)) return null
    return line.replaceRange(match.range, number + unit)
}

private fun atEnd(line: String, match: MatchResult) =
    line.substring(0, match.range.first).isBlank() || line.substring(match.range.last + 1).isBlank()

private fun digitFor(read: Char): Char = when (read) {
    'l', 'I', '|', 'i', 'J', 'j', '!' -> '1'
    'O', 'o' -> '0'
    'S', 's' -> '5'
    'B' -> '8'
    'Z', 'z' -> '2'
    else -> read
}
