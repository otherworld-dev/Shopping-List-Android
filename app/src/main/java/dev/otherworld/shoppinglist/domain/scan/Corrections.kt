package dev.otherworld.shoppinglist.domain.scan

import dev.otherworld.shoppinglist.domain.text.SmartInput
import kotlinx.serialization.Serializable

/** A name that was [read] off a photo and what the user changed it to, both without the amount. */
@Serializable
data class Correction(val read: String, val meant: String)

private const val MAX_CORRECTIONS = 200

private val BRACKETED = Regex("\\s*\\[[^\\]]*]")

/** An item name less anything in square brackets, which is a note ("Lasagna [On the menu]"). */
internal fun withoutNote(name: String): String = name.replace(BRACKETED, "").trim().ifEmpty { name.trim() }

/** The notes [withoutNote] takes off, if it takes any. */
internal fun noteOf(name: String): String? =
    BRACKETED.findAll(name).joinToString(" ") { it.value.trim() }.takeIf { it.isNotEmpty() && withoutNote(name) != name.trim() }

/** How [name] is compared: the same whatever its case, plural or note. */
internal fun SmartInput.scanKey(name: String): String = normalizeName(withoutNote(name))

/**
 * [known] with what can be learnt from [rows] having gone on a list, newest first. A row that was
 * cleared or put in by hand teaches nothing, and one kept as it was read takes back an earlier
 * correction of it.
 */
fun learnCorrections(known: List<Correction>, rows: List<ScanRow>, smartInput: SmartInput): List<Correction> {
    // A misread amount isn't part of the name.
    fun name(line: String): String {
        val plain = withoutPlus(line) ?: line
        return withoutNote(smartInput.parseIngredient(fixAmount(plain) ?: plain).name)
    }
    val seen = mutableSetOf<String>()
    val learnt = mutableListOf<Correction>()
    for (row in rows) {
        val read = name(row.read?.text ?: continue)
        val meant = name(row.text)
        if (read.isEmpty() || meant.isEmpty()) continue
        val key = smartInput.scanKey(read)
        seen += key
        if (key != smartInput.scanKey(meant)) learnt += Correction(read, meant)
    }
    return (learnt + known.filter { smartInput.scanKey(it.read) !in seen })
        .distinctBy { smartInput.scanKey(it.read) }
        .take(MAX_CORRECTIONS)
}
