package dev.otherworld.shoppinglist.ui.scan

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size

/** How a photo is zoomed into a frame: [scale] times its size, with its top left corner at [corner]. */
data class PhotoZoom(val scale: Float = 1f, val corner: Offset = Offset.Zero) {
    val isZoomed: Boolean get() = scale > 1f

    /**
     * Zoomed [by] around [centre], a point in the frame, and moved [pan]. The photo always fills
     * the [frame], so it can't be lost off the side.
     */
    fun changed(frame: Size, centre: Offset = Offset.Zero, pan: Offset = Offset.Zero, by: Float = 1f): PhotoZoom {
        val to = (scale * by).coerceIn(1f, MAX_ZOOM)
        val moved = centre + pan - (centre - corner) * (to / scale)
        return PhotoZoom(
            scale = to,
            corner = Offset(
                moved.x.coerceIn(frame.width * (1 - to), 0f),
                moved.y.coerceIn(frame.height * (1 - to), 0f),
            ),
        )
    }

    /** Where in the [frame] a place on the photo is, given as shares of its width and height. */
    fun toFrame(across: Float, down: Float, frame: Size): Offset =
        corner + Offset(across * frame.width * scale, down * frame.height * scale)

    /** The other way round: where on the photo [at] is, as shares of its width and height. */
    fun toPhoto(at: Offset, frame: Size): Offset =
        if (frame.isEmpty()) Offset.Zero else Offset((at.x - corner.x) / (frame.width * scale), (at.y - corner.y) / (frame.height * scale))

    /** How far down the photo the top of the [frame] is. */
    fun top(frame: Size): Float = toPhoto(Offset.Zero, frame).y

    /** How far across the photo the middle of a [frame] is, from 0 to 1. */
    fun middle(frame: Size): Float = if (frame.width > 0) (frame.width / 2 - corner.x) / (frame.width * scale) else 0.5f

    private companion object {
        const val MAX_ZOOM = 5f
    }
}
