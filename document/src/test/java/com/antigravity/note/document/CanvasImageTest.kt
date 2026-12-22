package com.antigravity.note.document

import com.antigravity.note.document.model.CanvasImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasImageTest {

    @Test
    fun testCanvasImagePropertiesAndHitTest() {
        val image = CanvasImage(
            id = "img_12345",
            assetRef = "hash_abcdef1234567890.webp",
            x = 100f,
            y = 150f,
            width = 400f,
            height = 300f,
            rotation = 0f,
            zIndex = 1
        )

        assertEquals(100f, image.x, 0.001f)
        assertEquals(150f, image.y, 0.001f)
        assertEquals(400f, image.width, 0.001f)
        assertEquals(300f, image.height, 0.001f)

        // Inside bounds
        assertTrue(image.contains(200f, 200f))
        assertTrue(image.contains(100f, 150f))
        assertTrue(image.contains(500f, 450f))

        // Outside bounds
        assertFalse(image.contains(90f, 150f))
        assertFalse(image.contains(505f, 200f))
        assertFalse(image.contains(200f, 460f))
    }

    @Test
    fun testCanvasImageJsonSerializationAndDeserialization() {
        val original = CanvasImage(
            id = "img_custom_999",
            assetRef = "hash_deadbeef.webp",
            x = 250.5f,
            y = 350.25f,
            width = 600f,
            height = 450f,
            rotation = 45f,
            zIndex = 3
        )

        val json = original.toJsonString()
        val parsed = CanvasImage.fromJson(json)

        assertNotNull(parsed)
        parsed?.let {
            assertEquals(original.id, it.id)
            assertEquals(original.type, it.type)
            assertEquals(original.assetRef, it.assetRef)
            assertEquals(original.x, it.x, 0.001f)
            assertEquals(original.y, it.y, 0.001f)
            assertEquals(original.width, it.width, 0.001f)
            assertEquals(original.height, it.height, 0.001f)
            assertEquals(original.rotation, it.rotation, 0.001f)
            assertEquals(original.zIndex, it.zIndex)
            assertFalse(it.isPageBackground)
        }
    }

    @Test
    fun testPageBackgroundCanvasImageRoundTrip() {
        val bg = CanvasImage(
            id = "pdf_bg_1",
            type = CanvasImage.TYPE_PAGE_BACKGROUND,
            assetRef = "hash_pdfpage1.webp",
            x = 0f,
            y = 120f,
            width = 2100f,
            height = 2730f,
            rotation = 0f,
            zIndex = -100
        )
        assertTrue(bg.isPageBackground)
        val parsed = CanvasImage.fromJson(bg.toJsonString())
        assertNotNull(parsed)
        assertTrue(parsed!!.isPageBackground)
        assertEquals(CanvasImage.TYPE_PAGE_BACKGROUND, parsed.type)
        assertEquals(-100, parsed.zIndex)
        assertEquals(2100f, parsed.width, 0.001f)
    }
}
