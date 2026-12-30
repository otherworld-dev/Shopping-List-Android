package dev.otherworld.shoppinglist.domain.scan

import org.junit.Assert.assertEquals
import org.junit.Test

class ColumnsTest {
    private fun straight(vararg across: Float) = across.map(Cut::straight)

    /** Where cuts are at the top. */
    private fun assertAcross(expected: List<Float>, cuts: List<Cut>) {
        assertEquals(expected.size, cuts.size)
        expected.zip(cuts) { across, cut -> assertEquals(across, cut.at(0f), 0.001f) }
    }

    @Test
    fun `a new cut goes in the middle of the widest column`() {
        assertAcross(listOf(0.5f), addCut(emptyList()))
        assertAcross(listOf(0.4f, 0.7f), addCut(straight(0.4f)))
    }

    @Test
    fun `a new cut can go where it's wanted, clear of the others`() {
        assertAcross(listOf(0.3f), addCut(emptyList(), near = 0.3f))
        assertAcross(listOf(0.1f), addCut(emptyList(), near = 0.02f))
        assertAcross(listOf(0.5f, 0.6f), addCut(straight(0.5f), near = 0.52f))
        // There's no room between the first two.
        assertAcross(listOf(0.2f, 0.35f, 0.45f), addCut(straight(0.2f, 0.35f), near = 0.3f))
    }

    @Test
    fun `there are never more than four columns`() {
        assertEquals(3, (1..6).fold(emptyList<Cut>()) { cuts, _ -> addCut(cuts) }.size)
    }

    @Test
    fun `a cut stops short of its neighbours and the edges`() {
        assertAcross(listOf(0.6f, 0.7f), moveCut(straight(0.3f, 0.7f), 0, 0.9f))
        assertAcross(listOf(0.1f), moveCut(straight(0.5f), 0, -2f))
        assertAcross(listOf(0.9f), moveCut(straight(0.5f), 0, 2f))
    }

    @Test
    fun `moving a point bends the line there, and moving the line keeps its shape`() {
        val bent = movePoint(straight(0.5f), 0, point = 1, across = 0.1f, down = 0.2f)
        assertEquals(0.6f, bent[0].at(0.7f), 0.001f)
        assertEquals(0.5f, bent[0].at(1f), 0.001f)
        assertEquals(0.55f, bent[0].at(0.35f), 0.001f)
        assertEquals(0.5f, moveCut(bent, 0, -0.1f)[0].at(0.7f), 0.001f)
        // It bulges to the right, so that's what gets there first.
        assertEquals(0.9f, moveCut(bent, 0, 1f)[0].at(0.7f), 0.001f)
    }

    @Test
    fun `the ends of a line stay at the top and bottom, and a point between its neighbours`() {
        val ends = movePoint(movePoint(straight(0.5f), 0, 0, 0.1f, 0.3f), 0, 2, 0f, -0.3f)
        assertEquals(CutPoint(0.6f, 0f), ends[0].points.first())
        assertEquals(1f, ends[0].points.last().down)
        assertEquals(0.98f, movePoint(straight(0.5f), 0, 1, 0f, 5f)[0].points[1].down, 0.001f)
    }

    @Test
    fun `a point can't be moved into the next line, but can slide along it`() {
        val cuts = straight(0.4f, 0.6f)
        assertEquals(cuts, movePoint(cuts, 0, 1, 0.15f, 0f))
        assertEquals(CutPoint(0.4f, 0.7f).down, movePoint(cuts, 0, 1, 0.15f, 0.2f)[0].points[1].down, 0.001f)
    }

    @Test
    fun `points can be added anywhere on a line and taken off again, but for its ends`() {
        val bent = movePoint(straight(0.5f), 0, 1, 0.1f, 0f)
        val added = addPoint(bent, 0, 0.25f)
        assertEquals(listOf(0f, 0.25f, 0.5f, 1f), added[0].points.map { it.down })
        assertEquals(0.55f, added[0].points[1].across, 0.001f)
        assertEquals(bent, removePoint(added, 0, 1))
        assertEquals(bent, removePoint(bent, 0, 0))
        assertEquals(bent, removePoint(bent, 0, 2))
        // On top of another.
        assertEquals(bent, addPoint(bent, 0, 0.505f))
        assertEquals(20, (1..99).fold(bent) { cuts, i -> addPoint(cuts, 0, i / 100f) }[0].points.size)
    }

    @Test
    fun `columns are between the cuts, as wide as they bend`() {
        val columns = columnShapes(movePoint(straight(0.5f), 0, 1, 0.1f, 0f))
        assertEquals(listOf(0f, 0.5f), columns.map { it.from })
        assertEquals(0.6f, columns[0].to, 0.001f)
        assertEquals(1f, columns[1].to, 0.001f)
        assertEquals(1, columnShapes(emptyList()).size)
    }

    private fun page(vararg corners: Pair<Float, Float>) = Page(corners.map { (across, down) -> CutPoint(across, down) })

    @Test
    fun `a corner goes where it's put, but not off the photo`() {
        val moved = moveCorner(PhotoLayout(), 0, 0.1f, 0.05f).page
        assertEquals(CutPoint(0.1f, 0.05f), moved.corners[0])
        assertEquals(Page.WHOLE.corners.drop(1), moved.corners.drop(1))
        assertEquals(PhotoLayout(), moveCorner(PhotoLayout(), 2, 0.5f, 0.5f))
    }

    @Test
    fun `the page can't run into a line, turn inside out or lose a corner`() {
        val layout = PhotoLayout(straight(0.4f))
        assertEquals(layout, moveCorner(layout, 0, 0.35f, 0f))
        // Stopped by the line, it can still go down.
        assertEquals(CutPoint(0f, 0.1f), moveCorner(layout, 0, 0.35f, 0.1f).page.corners[0])
        assertEquals(PhotoLayout(), moveCorner(PhotoLayout(), 0, 0.9f, 0f))
        // It would be past the line between its neighbours.
        val dented = moveCorner(PhotoLayout(), 0, 0.6f, 0.6f)
        assertEquals(CutPoint(0.6f, 0f), dented.page.corners[0])
    }

    @Test
    fun `lines stay inside a page at an angle`() {
        val page = page(0.2f to 0f, 0.8f to 0f, 0.9f to 1f, 0.3f to 1f)
        assertAcross(listOf(0.55f), addCut(emptyList(), page = page))
        // The left side is furthest in at the bottom, and the right one at the top.
        assertAcross(listOf(0.4f), moveCut(straight(0.55f), 0, -1f, page))
        assertAcross(listOf(0.7f), moveCut(straight(0.55f), 0, 1f, page))
    }

    @Test
    fun `columns end at the top and bottom of the page`() {
        val bent = Cut(listOf(CutPoint(0.7f, -0.5f), CutPoint(0.5f, 0.5f), CutPoint(0.5f, 1.5f)))
        val (left, right) = columnShapes(listOf(bent))
        assertEquals(listOf(0f, 0.5f, 1f), left.right.points.map { it.down })
        // Half way back from the bend above the page.
        assertEquals(0.6f, left.to, 0.001f)
        assertEquals(0.5f, right.from, 0.001f)
    }

    @Test
    fun `a cut comes back as it was saved`() {
        val cut = movePoint(straight(0.51234f), 0, 1, 0.0123f, 0.2f)[0]
        assertEquals(cut, Cut.restore(cut.save()))
    }
}
