package dev.otherworld.shoppinglist.domain.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmountsTest {
    @Test
    fun `puts a misread weight or volume right`() {
        assertEquals("1kg Chicken necks", fixAmount("lka Chicken necks"))
        assertEquals("1kg Chicken necks", fixAmount("I kg Chicken necks"))
        assertEquals("1kg Chicken necks", fixAmount("Jke Chicken necks"))
        assertEquals("1kg Chicken necks", fixAmount("JKE Chicken necks"))
        assertEquals("Chicken necks 1kg", fixAmount("Chicken necks JKE"))
        assertEquals("Pasta salad 400g", fixAmount("Pasta salad 4OOG"))
        assertEquals("250ml Cream", fixAmount("2SOmL Cream"))
        assertEquals("Pasta salad 400g", fixAmount("Pasta salad 4OOq"))
        assertEquals("Pasta salad 400g", fixAmount("Pasta salad 4009"))
        assertEquals("250ml Cream", fixAmount("2SOmI Cream"))
        assertEquals("100ml Cream", fixAmount("lOOml Cream"))
    }

    @Test
    fun `a letter on its own in front is a one`() {
        assertEquals("1 Milk", fixAmount("l Milk"))
    }

    @Test
    fun `leaves what's right, and what's only a word, alone`() {
        listOf(
            "1kg Chicken necks", "1 Kg Chicken necks", "Pasta salad 400g", "4 Milk", "Milk",
            "Fire log", "Ska record", "Sky blue icing", "Joke book", "Like milk", "Lamb", "Large eggs", "Vitamin B", "Chips 1 kg pack",
            "Pasta salad 400G", "250mL Cream", "1KG Chicken necks", "SKY BLUE ICING", "SKA RECORD", "LIKE MILK", "JOKE BOOK", "FIRE LOG", "BIG BAG",
        ).forEach { assertNull(it, fixAmount(it)) }
    }

    @Test
    fun `a plus asks for more`() {
        assertEquals("4 Milk", withoutPlus("+4 Milk"))
        assertEquals("4 Milk", withoutPlus("+ 4 Milk"))
        assertEquals("4 Milk", withoutPlus("Milk +4"))
        assertEquals("500g Rice", withoutPlus("Rice + 500g"))
        listOf("4 Milk", "Milk", "Milk + eggs", "+ Milk", "Vitamin C+", "2 + 1 Milk").forEach { assertEquals(null, withoutPlus(it)) }
    }
}
