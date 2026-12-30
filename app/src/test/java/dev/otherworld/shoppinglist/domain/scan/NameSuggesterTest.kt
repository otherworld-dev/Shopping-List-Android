package dev.otherworld.shoppinglist.domain.scan

import dev.otherworld.shoppinglist.domain.text.SmartInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NameSuggesterTest {
    private val suggester = NameSuggester(
        listOf("Bega cheese", "Lean Cuisine lamb", "milk", "chicken necks", "tomatoes", "tea", "veal", "lasagna"),
        listOf(Correction("Chicken Waterarmagnara", "Chicken Parmigiana"), Correction("Pes", "Peas")),
        SmartInput.english(),
    )

    private fun suggestions(line: String) = suggester.suggest(line).suggestions

    @Test
    fun `offers a known name that is a letter or two out`() {
        assertEquals(listOf("Bega cheese"), suggestions("Bege Cheese"))
        assertEquals(listOf("Lean Cuisine lamb"), suggestions("Learn Cuisine Lamb"))
    }

    @Test
    fun `keeps the amount, and starts with a capital`() {
        assertEquals(listOf("4 Milk"), suggestions("4 Mikk"))
        assertEquals(listOf("Milk"), suggestions("mikk"))
    }

    @Test
    fun `leaves a line alone when the name is known, whatever its case or number`() {
        assertEquals(emptyList<String>(), suggestions("Tomato"))
        assertEquals(emptyList<String>(), suggestions("2 MILK"))
    }

    @Test
    fun `offers nothing for a name that is far off, or too short to tell`() {
        assertEquals(emptyList<String>(), suggestions("Pasta salad"))
        assertEquals(emptyList<String>(), suggestions("pea"))
    }

    @Test
    fun `a short name has to start with the same letter`() {
        assertEquals(emptyList<String>(), suggestions("Meals"))
    }

    @Test
    fun `a note in brackets is kept, but not compared`() {
        assertEquals(listOf("Lasagna [On the menu]"), suggestions("Lasagno [On the menu]"))
    }

    @Test
    fun `offers what a misreading like this one was changed to before`() {
        assertEquals(listOf("2 Chicken Parmigiana"), suggestions("2 Chicken Watermagnara"))
        assertEquals(listOf("Peas"), suggestions("Pes"))
        assertEquals(emptyList<String>(), suggestions("Chicken Parmigiana"))
    }

    @Test
    fun `offers the amount put right, whether or not the name is known`() {
        assertEquals(listOf("1kg Chicken necks"), suggestions("lka Chicken necks"))
        assertEquals(listOf("1kg Turkey wings"), suggestions("lka Turkey wings"))
    }

    @Test
    fun `a name that only differs in its punctuation isn't offered`() {
        val suggester = NameSuggester(listOf("Fish & chip's"), emptyList(), SmartInput.english())
        assertEquals(emptyList<String>(), suggester.suggest("Fish & chips").suggestions)
    }

    private fun rows(vararg lines: String) = lines.mapIndexed { i, line -> ScanRow(i, line, ScannedLine(line)) }

    private val crackers = NameSuggester(
        listOf("Peckish Air Bake Original Rice Crackers", "milk", "chocolate", "milk chocolate", "Meals", "original"),
        emptyList(),
        SmartInput.english(),
    )

    @Test
    fun `offers to join an item over several lines, wherever they were broken`() {
        listOf(
            rows("4 Milk", "Peckish Am Bake", "Original Rice", "Cracks", "Meals"),
            rows("Peckish", "Air Bake Original", "Rice Crackers", "Meals"),
            rows("Meals", "Peckish Am Bake", "Original Rice Cracks"),
            rows("Peckish Air", "Bake Orig", "inal Rice", "Crackers"),
        ).forEach { rows ->
            val offer = crackers.joins(rows).single()
            assertEquals("Peckish Air Bake Original Rice Crackers", offer.name)
            assertEquals(rows.filter { it.text != "Meals" && it.text != "4 Milk" }, offer.rows)
            val after = acceptJoin(rows, offer)
            assertEquals(rows.size - offer.rows.size + 1, after.size)
            assertEquals(1, after.count { it.text == offer.name })
        }
    }

    @Test
    fun `keeps the amount when joining`() {
        assertEquals("2 Peckish Air Bake Original Rice Crackers", crackers.joins(rows("2 Peckish Air Bake", "Original Rice Crackers")).single().name)
    }

    @Test
    fun `doesn't join items that are each known, or tack one on to a whole name`() {
        assertEquals(emptyList<JoinOffer>(), crackers.joins(rows("Milk", "Chocolate", "Bread")))
        assertEquals(emptyList<JoinOffer>(), crackers.joins(rows("Tea", "Peckish Am Bake Original Rice Cracks", "Meals")))
    }

    @Test
    fun `an offer goes once one of its lines is changed`() {
        val rows = rows("Peckish Am Bake", "Original Rice Cracks")
        val offer = crackers.joins(rows).single()
        assertEquals(true, offer.fits(rows))
        val changed = rows.map { if (it.id == 1) it.copy(text = "Rice") else it }
        assertEquals(false, offer.fits(changed))
        assertEquals(changed, acceptJoin(changed, offer))
    }

    @Test
    fun `the line stays as it was read until a suggestion is picked`() {
        assertEquals("Bege Cheese", suggester.suggest("Bege Cheese").text)
    }

    @Test
    fun `distance counts letters and gives up over the limit`() {
        assertEquals(0, distance("milk", "milk", 1))
        assertEquals(1, distance("milk", "mil", 1))
        assertNull(distance("milk", "bread", 2))
    }

    @Test
    fun `a plus stays on what's suggested`() {
        assertEquals(listOf("+2 Peckish Air Bake Original Rice Crackers"), crackers.suggest("+2 Peckish Am Bake Original Rice Cracks").suggestions)
        assertEquals("+2 Peckish Air Bake Original Rice Crackers", crackers.joins(rows("+2 Peckish Air Bake", "Original Rice Crackers")).single().name)
    }
}
