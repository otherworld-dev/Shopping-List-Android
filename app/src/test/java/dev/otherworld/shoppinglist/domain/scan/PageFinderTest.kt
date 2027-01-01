package dev.otherworld.shoppinglist.domain.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PageFinderTest {
    private val width = 160
    private val height = 90
    private val paper = 0xFFB8B4B0.toInt()
    private val blanket = 0xFFA07848.toInt()
    private val pen = 0xFF202020.toInt()

    /** A picture that's [inside] between two sides, each given for how far down it is, and [outside] elsewhere. */
    private fun picture(
        left: (Int) -> Int,
        right: (Int) -> Int,
        down: IntRange,
        inside: Int = paper,
        outside: Int = blanket,
    ) = IntArray(width * height) {
        val x = it % width
        val y = it / width
        when {
            y !in down || x !in left(y)..right(y) -> outside
            // A line of writing, and the one between two columns.
            y % 12 == 0 && x % 9 < 6 || x == 80 -> if (inside == paper) pen else inside
            else -> inside
        }
    }

    private fun assertCorners(page: Page?, vararg expected: Pair<Float, Float>) {
        assertNotNull(page)
        page!!.corners.zip(expected).forEach { (corner, place) ->
            assertEquals(place.first, corner.across, 0.03f)
            assertEquals(place.second, corner.down, 0.04f)
        }
    }

    @Test
    fun `finds a page with writing on it`() {
        val page = findPage(picture({ 32 }, { 128 }, 9..80), width, height)
        assertCorners(page, 0.2f to 0.1f, 0.8f to 0.1f, 0.8f to 0.9f, 0.2f to 0.9f)
    }

    @Test
    fun `finds one at an angle that runs off the photo`() {
        val page = findPage(picture({ 40 - it / 6 }, { 120 + it / 8 }, 9..89), width, height)
        assertCorners(page, 0.24f to 0.1f, 0.76f to 0.1f, 0.82f to 1f, 0.16f to 1f)
        assertEquals(1f, page!!.corners[2].down)
    }

    @Test
    fun `gives up when there's nothing like a page`() {
        // Too small, all one colour, a triangle, and hardly a picture.
        assertNull(findPage(picture({ 70 }, { 90 }, 35..55), width, height))
        assertNull(findPage(IntArray(width * height) { blanket }, width, height))
        assertNull(findPage(picture({ 80 - it * 3 / 4 }, { 80 + it * 3 / 4 }, 0..89), width, height))
        assertNull(findPage(IntArray(100), 10, 10))
    }
}
