package dev.otherworld.shoppinglist.domain.scan

import kotlin.math.abs

/*
 * Where a photo of a list is cut into columns. A model reads a column on its own much better than
 * a page of them. Places on the photo are shares of its width and height, from 0 to 1.
 */

const val MAX_COLUMNS = 4

/** The narrowest a column can be made, anywhere down it. */
private const val MIN_COLUMN = 0.1f

/** How close to each other the points of a cut can be, and how many it can have. */
private const val MIN_POINT_GAP = 0.02f
private const val MAX_POINTS = 20

/** The shortest the sides of the page can be. */
private const val MIN_PAGE = 0.2f

private const val ROUNDING = 0.0001f

data class CutPoint(val across: Float, val down: Float)

/**
 * A line from the top of the photo to the bottom that bends at its [points], to follow one drawn
 * by hand. They're in order, the first at the very top and the last at the very bottom.
 */
data class Cut(val points: List<CutPoint>) {
    /** How far across the line is, this far [down]. */
    fun at(down: Float): Float {
        val next = points.indexOfFirst { it.down >= down }
        if (next == 0) return points.first().across
        if (next < 0) return points.last().across
        val (from, to) = points[next - 1] to points[next]
        return from.across + (to.across - from.across) * (down - from.down) / (to.down - from.down)
    }

    /** The part of the line between [top] and [bottom]. */
    fun within(top: Float, bottom: Float) = Cut(
        listOf(CutPoint(at(top), top)) + points.filter { it.down > top && it.down < bottom } + CutPoint(at(bottom), bottom),
    )

    fun save(): String = points.joinToString(" ") { "${it.across},${it.down}" }

    companion object {
        fun straight(across: Float) = Cut(listOf(0f, 0.5f, 1f).map { CutPoint(across, it) })

        fun restore(saved: String) = Cut(
            saved.split(' ').map { point -> point.split(',').map(String::toFloat).let { CutPoint(it[0], it[1]) } },
        )
    }
}

/**
 * Where on the photo the page with the list is. Seen at an angle it's no rectangle, so it's kept
 * as its [corners], clockwise from the top left.
 */
data class Page(val corners: List<CutPoint>) {
    val left: Cut get() = Cut(listOf(corners[0], corners[3]))
    val right: Cut get() = Cut(listOf(corners[1], corners[2]))

    /** With one [corner] moved, though not off the photo. */
    fun moved(corner: Int, across: Float, down: Float) = Page(
        corners.mapIndexed { i, it ->
            if (i == corner) CutPoint((it.across + across).coerceIn(0f, 1f), (it.down + down).coerceIn(0f, 1f)) else it
        },
    )

    companion object {
        val WHOLE = Page(listOf(CutPoint(0f, 0f), CutPoint(1f, 0f), CutPoint(1f, 1f), CutPoint(0f, 1f)))

        /** A little inside the photo, to show that the corners can be moved. */
        val INSET = Page(listOf(CutPoint(0.06f, 0.06f), CutPoint(0.94f, 0.06f), CutPoint(0.94f, 0.94f), CutPoint(0.06f, 0.94f)))
    }
}

/** What of a photo to read: the [page], in columns between [cuts]. */
data class PhotoLayout(val cuts: List<Cut> = emptyList(), val page: Page = Page.WHOLE)

/**
 * [cuts] with a straight one more, as close to [near] as there's room for a column on each side
 * of it, or in the middle of the widest column when that's null.
 */
fun addCut(cuts: List<Cut>, near: Float? = null, page: Page = Page.WHOLE): List<Cut> {
    if (cuts.size >= MAX_COLUMNS - 1) return cuts
    val lefts = (listOf(page.left) + cuts).map { cut -> cut.points.maxOf { it.across } }
    val rights = (cuts + page.right).map { cut -> cut.points.minOf { it.across } }
    val room = lefts.zip(rights) { left, right -> left + MIN_COLUMN to right - MIN_COLUMN }.filter { (from, to) -> from <= to }
    val across = if (near == null) {
        room.maxByOrNull { (from, to) -> to - from }?.let { (from, to) -> (from + to) / 2 }
    } else {
        room.map { (from, to) -> near.coerceIn(from, to) }.minByOrNull { abs(it - near) }
    }
    return if (across == null) cuts else (cuts + Cut.straight(across)).sortedBy { it.at(0f) }
}

/** [cuts] with all of the one at [index] moved [by], as far as its neighbours let it. */
fun moveCut(cuts: List<Cut>, index: Int, by: Float, page: Page = Page.WHOLE): List<Cut> {
    val cut = cuts.getOrNull(index) ?: return cuts
    val left = cuts.getOrNull(index - 1) ?: page.left
    val right = cuts.getOrNull(index + 1) ?: page.right
    val downs = downsOf(cut, left, right)
    val least = downs.maxOf { left.at(it) + MIN_COLUMN - cut.at(it) }
    val most = downs.minOf { right.at(it) - MIN_COLUMN - cut.at(it) }
    if (least > most) return cuts
    val moved = by.coerceIn(least, most)
    return cuts.with(index, Cut(cut.points.map { it.copy(across = it.across + moved) }))
}

/** [cuts] with one [point] of the one at [index] moved. The end ones stay at the top and bottom. */
fun movePoint(
    cuts: List<Cut>,
    index: Int,
    point: Int,
    across: Float,
    down: Float,
    page: Page = Page.WHOLE,
): List<Cut> {
    val points = cuts.getOrNull(index)?.points ?: return cuts
    val from = points.getOrNull(point) ?: return cuts
    val newDown = if (point == 0 || point == points.lastIndex) {
        from.down
    } else {
        val top = points[point - 1].down + MIN_POINT_GAP
        val bottom = points[point + 1].down - MIN_POINT_GAP
        if (top > bottom) from.down else (from.down + down).coerceIn(top, bottom)
    }
    val newAcross = from.across + across
    // Held up in one direction by the next line, it can still go in the other.
    return listOf(CutPoint(newAcross, newDown), CutPoint(newAcross, from.down), CutPoint(from.across, newDown))
        .map { cuts.with(index, Cut(points.toMutableList().also { all -> all[point] = it })) }
        .firstOrNull { fits(it, index, page) } ?: cuts
}

/** [cuts] with another point to bend the one at [index] by, this far [down] it. */
fun addPoint(cuts: List<Cut>, index: Int, down: Float): List<Cut> {
    val cut = cuts.getOrNull(index) ?: return cuts
    if (cut.points.size >= MAX_POINTS || cut.points.any { abs(it.down - down) < MIN_POINT_GAP }) return cuts
    return cuts.with(index, Cut((cut.points + CutPoint(cut.at(down), down)).sortedBy { it.down }))
}

/** [cuts] without one [point] of the one at [index]. The end ones stay. */
fun removePoint(cuts: List<Cut>, index: Int, point: Int, page: Page = Page.WHOLE): List<Cut> {
    val points = cuts.getOrNull(index)?.points ?: return cuts
    if (point <= 0 || point >= points.lastIndex) return cuts
    // Straighter without it, it could run into the next one.
    return cuts.with(index, Cut(points.filterIndexed { i, _ -> i != point })).takeIf { fits(it, index, page) } ?: cuts
}

/** [layout] with one [corner] of the page moved, as far as the lines and the photo let it. */
fun moveCorner(layout: PhotoLayout, corner: Int, across: Float, down: Float): PhotoLayout =
    // Held up in one direction, it can still go in the other.
    listOf(across to down, across to 0f, 0f to down)
        .map { (x, y) -> layout.copy(page = layout.page.moved(corner, x, y)) }
        .firstOrNull { it.pageFits() } ?: layout

/** Whether the page is a shape that can be straightened, with room in it for the columns. */
internal fun PhotoLayout.pageFits(): Boolean {
    val (topLeft, topRight, bottomRight, bottomLeft) = page.corners
    val bigEnough = topRight.across - topLeft.across >= MIN_PAGE - ROUNDING &&
        bottomRight.across - bottomLeft.across >= MIN_PAGE - ROUNDING &&
        bottomLeft.down - topLeft.down >= MIN_PAGE - ROUNDING &&
        bottomRight.down - topRight.down >= MIN_PAGE - ROUNDING
    // Always turning the same way going round it, or it couldn't be straightened.
    val bulges = page.corners.indices.all { i ->
        val (a, b, c) = List(3) { page.corners[(i + it) % 4] }
        (b.across - a.across) * (c.down - b.down) - (b.down - a.down) * (c.across - b.across) > 0
    }
    return bigEnough && bulges && cuts.indices.all { fits(cuts, it, page) }
}

private fun List<Cut>.with(index: Int, cut: Cut) = toMutableList().also { it[index] = cut }

/** Whether the cut at [index] leaves room for the columns beside it, all the way down. */
private fun fits(cuts: List<Cut>, index: Int, page: Page): Boolean {
    val cut = cuts[index]
    val left = cuts.getOrNull(index - 1) ?: page.left
    val right = cuts.getOrNull(index + 1) ?: page.right
    return downsOf(cut, left, right).all {
        cut.at(it) - left.at(it) >= MIN_COLUMN - ROUNDING && right.at(it) - cut.at(it) >= MIN_COLUMN - ROUNDING
    }
}

/** Everywhere one of [cuts] bends: between those they're straight, so nothing's closer than there. */
private fun downsOf(vararg cuts: Cut): List<Float> = cuts.flatMap { cut -> cut.points.map { it.down } }.distinct()

/** A column of the page, between two cuts or a cut and the side of it. */
data class ColumnShape(val left: Cut, val right: Cut) {
    /** How far across the page it reaches, bends and all. */
    val from: Float get() = left.points.minOf { it.across }
    val to: Float get() = right.points.maxOf { it.across }
}

/** The columns between [cuts], left to right, once those are given as shares of the straightened page. */
fun columnShapes(cuts: List<Cut>): List<ColumnShape> =
    (listOf(Cut.straight(0f)) + cuts + Cut.straight(1f)).map { it.within(0f, 1f) }.zipWithNext(::ColumnShape)
