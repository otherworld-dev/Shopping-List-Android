package dev.otherworld.shoppinglist.domain.scan

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/*
 * Guesses where the page is in a photo, to save dragging its corners there. Paper is taken to be
 * the bright, colourless part around the middle: straight lines are fitted to the edges of that,
 * as they hold up better than its corners, which are often in shadow or curled.
 */

/** How long the longest edge of the picture given to [findPage] should be. It needs no more. */
const val PAGE_FINDER_EDGE = 160

/** Paper differs from its own usual lightness by up to this, with shadows on it, and less in colour. */
private const val LIGHTNESS_RANGE = 40
private const val COLOUR_RANGE = 12

/** Less of the photo than this, or an outline it doesn't fill, and it's something else. */
private const val MIN_SHARE = 0.15f
private val FILLED = 0.9f..1.1f

/** How far outside its edges to go: a little background does less harm than a clipped word. */
private const val MARGIN = 0.01f

/** This close to the side of the photo, the page probably runs off it. */
private const val AT_SIDE = 0.02f

/** The page in a picture [width] wide of ARGB [pixels], or null when there's nothing that's surely one. */
fun findPage(pixels: IntArray, width: Int, height: Int): Page? {
    if (width < 20 || height < 20) return null
    val region = largestRegion(paperLike(withoutInk(pixels, width, height), width, height), width, height)
    if (region.size < MIN_SHARE * width * height) return null

    // The first and last of the region in each row and column.
    val rows = sortedMapOf<Int, IntRange>()
    val columns = sortedMapOf<Int, IntRange>()
    for (i in region) {
        val x = i % width
        val y = i / width
        rows[y] = rows[y]?.let { min(it.first, x)..max(it.last, x) } ?: x..x
        columns[x] = columns[x]?.let { min(it.first, y)..max(it.last, y) } ?: y..y
    }
    val left = fitLine(rows.mapValues { it.value.first }.toList()) ?: return null
    val right = fitLine(rows.mapValues { it.value.last }.toList()) ?: return null
    val top = fitLine(columns.mapValues { it.value.first }.toList()) ?: return null
    val bottom = fitLine(columns.mapValues { it.value.last }.toList()) ?: return null

    val corners = listOf(meet(left, top), meet(right, top), meet(right, bottom), meet(left, bottom))
    val outline = corners.indices.sumOf { i ->
        val (x1, y1) = corners[i]
        val (x2, y2) = corners[(i + 1) % 4]
        (x1 * y2 - x2 * y1).toDouble()
    } / 2
    if (outline <= 0 || (region.size / outline).toFloat() !in FILLED) return null

    val page = Page(
        corners.mapIndexed { i, (x, y) ->
            CutPoint(
                across = toShare((x + 0.5f) / width, outward = if (i == 0 || i == 3) -MARGIN else MARGIN),
                down = toShare((y + 0.5f) / height, outward = if (i < 2) -MARGIN else MARGIN),
            )
        },
    )
    // All of the photo is as likely to be a bench as a page.
    return page.takeIf { it != Page.WHOLE && PhotoLayout(page = it).pageFits() }
}

private fun toShare(place: Float, outward: Float): Float {
    val moved = place + outward
    return if (moved < AT_SIDE) 0f else if (moved > 1 - AT_SIDE) 1f else moved
}

/** Each pixel as the lightest around it, which wipes out strokes of a pen. */
private fun withoutInk(pixels: IntArray, width: Int, height: Int): IntArray = IntArray(pixels.size) { i ->
    var r = 0
    var g = 0
    var b = 0
    for (y in max(0, i / width - 2)..min(height - 1, i / width + 2)) {
        for (x in max(0, i % width - 2)..min(width - 1, i % width + 2)) {
            val p = pixels[y * width + x]
            r = max(r, p shr 16 and 0xFF)
            g = max(g, p shr 8 and 0xFF)
            b = max(b, p and 0xFF)
        }
    }
    (r shl 16) or (g shl 8) or b
}

private fun lightness(p: Int) = ((p shr 16 and 0xFF) + (p shr 8 and 0xFF) + (p and 0xFF)) / 3

/** From 0 for a grey. */
private fun colour(p: Int): Int {
    val r = p shr 16 and 0xFF
    val g = p shr 8 and 0xFF
    val b = p and 0xFF
    return maxOf(r, g, b) - minOf(r, g, b)
}

/** Which pixels are like the paper, going by the lighter and greyer of those around the middle. */
private fun paperLike(pixels: IntArray, width: Int, height: Int): BooleanArray {
    val middle = (height / 4 until 3 * height / 4).flatMap { y -> (width / 4 until 3 * width / 4).map { x -> pixels[y * width + x] } }
        .sortedBy { lightness(it) - 2 * colour(it) }
    val paper = middle[middle.size * 7 / 10]
    return BooleanArray(pixels.size) {
        abs(lightness(pixels[it]) - lightness(paper)) < LIGHTNESS_RANGE && colour(pixels[it]) < colour(paper) + COLOUR_RANGE
    }
}

/** The most pixels that are [paper] and all touch. */
private fun largestRegion(paper: BooleanArray, width: Int, height: Int): List<Int> {
    val seen = BooleanArray(paper.size)
    var largest = emptyList<Int>()
    for (start in paper.indices) {
        if (!paper[start] || seen[start]) continue
        // Grows as it's gone through.
        val region = mutableListOf(start)
        seen[start] = true
        var next = 0
        while (next < region.size) {
            val i = region[next++]
            fun visit(j: Int) {
                if (paper[j] && !seen[j]) {
                    seen[j] = true
                    region += j
                }
            }
            if (i % width > 0) visit(i - 1)
            if (i % width < width - 1) visit(i + 1)
            if (i >= width) visit(i - width)
            if (i / width < height - 1) visit(i + width)
        }
        if (region.size > largest.size) largest = region
    }
    return largest
}

/** A line of [slope] through [at] at 0. */
private data class Line(val slope: Float, val at: Float)

/** The line most of [points] are on, going by medians so a bump doesn't tilt it, and leaving out the ends. */
private fun fitLine(points: List<Pair<Int, Int>>): Line? {
    val used = points.subList(points.size * 15 / 100, points.size * 85 / 100)
    val slopes = used.flatMapIndexed { i, (x1, y1) ->
        used.drop(i + 1).filter { it.first - x1 > used.size / 3 }.map { (x2, y2) -> (y2 - y1).toFloat() / (x2 - x1) }
    }
    if (slopes.isEmpty()) return null
    val slope = slopes.median()
    return Line(slope, used.map { (x, y) -> y - slope * x }.median())
}

private fun List<Float>.median(): Float = sorted()[size / 2]

/** Where [side], which gives across from down, crosses [end], which gives down from across. */
private fun meet(side: Line, end: Line): Pair<Float, Float> {
    val y = (end.slope * side.at + end.at) / (1 - end.slope * side.slope)
    return side.slope * y + side.at to y
}
