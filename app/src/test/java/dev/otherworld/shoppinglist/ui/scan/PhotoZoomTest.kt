package dev.otherworld.shoppinglist.ui.scan

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoZoomTest {
    private val frame = Size(1000f, 800f)

    @Test
    fun `what's between the fingers stays there`() {
        val centre = Offset(400f, 300f)
        val zoom = PhotoZoom().changed(frame, centre, by = 2f).changed(frame, centre, by = 1.5f)
        assertEquals(3f, zoom.scale, 0.001f)
        // The same part of the photo, from its own corner, as before zooming.
        assertEquals(400f, (centre.x - zoom.corner.x) / zoom.scale, 0.01f)
        assertEquals(300f, (centre.y - zoom.corner.y) / zoom.scale, 0.01f)
    }

    @Test
    fun `it can't be moved off the frame`() {
        val zoom = PhotoZoom().changed(frame, by = 2f)
        assertEquals(Offset(0f, 0f), zoom.changed(frame, pan = Offset(500f, 500f)).corner)
        assertEquals(Offset(-1000f, -800f), zoom.changed(frame, pan = Offset(-5000f, -5000f)).corner)
    }

    @Test
    fun `knows what's in the middle of the frame`() {
        assertEquals(0.5f, PhotoZoom().middle(frame), 0.001f)
        assertEquals(0.75f, PhotoZoom(2f, Offset(-1000f, 0f)).middle(frame), 0.001f)
    }

    @Test
    fun `finds a place on the photo in the frame and back`() {
        val zoom = PhotoZoom(2f, Offset(-1000f, -400f))
        val at = zoom.toFrame(0.75f, 0.5f, frame)
        assertEquals(Offset(500f, 400f), at)
        assertEquals(Offset(0.75f, 0.5f), zoom.toPhoto(at, frame))
        assertEquals(0.25f, zoom.top(frame), 0.001f)
    }

    @Test
    fun `it goes from the whole photo to five times`() {
        assertEquals(PhotoZoom(), PhotoZoom(2f, Offset(-300f, -300f)).changed(frame, by = 0.1f))
        assertEquals(5f, PhotoZoom().changed(frame, by = 50f).scale, 0.001f)
    }
}
