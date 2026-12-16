package com.cloudimage.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UI-audit R18: the crop preview's geometry. Every expectation is
 * recomputed from the definitions in [CropRegionMath] — the model is
 * the standard cropper contract: a fixed cover scale, drags clamped to
 * the covering range, and a visible window that can never leave the
 * image.
 */
class CropRegionMathTest {
    // A modern phone's screen: 1080x2340 → 0.4615.
    private val phoneAspect = 1080f / 2340f

    @Test
    fun fullImageRectIsTheNoCropDefault() {
        assertTrue(CropRect.FULL.isFullImage)
        val rect = CropRect(left = 0.25f, top = 0.1f, right = 0.75f, bottom = 0.9f)
        assertFalse(rect.isFullImage)
        assertEquals(0.5f, rect.widthFraction, 1e-6f)
        assertEquals(0.8f, rect.heightFraction, 1e-6f)
    }

    @Test
    fun invalidRectsAreRejected() {
        assertThrows { CropRect(left = 0.7f, top = 0f, right = 0.3f, bottom = 1f) }
        assertThrows { CropRect(left = -0.1f, top = 0f, right = 1f, bottom = 1f) }
        assertThrows { CropRect(left = 0f, top = 0f, right = 1.2f, bottom = 1f) }
        assertThrows { CropRect(left = 0f, top = 0.8f, right = 1f, bottom = 0.2f) }
    }

    @Test
    fun coverScaleCoversTheNarrowerAxis() {
        // A wide 16:9 image in a 0.4615 frame: height covers at 1.
        assertEquals(1f, CropRegionMath.coverScale(phoneAspect, 16f / 9f), 1e-4f)
        // A taller-than-frame image (0.4): the frame's width demands more.
        assertEquals(phoneAspect / 0.4f, CropRegionMath.coverScale(phoneAspect, 0.4f), 1e-4f)
        // Same aspect: exactly 1.
        assertEquals(1f, CropRegionMath.coverScale(phoneAspect, phoneAspect), 1e-6f)
    }

    @Test
    fun sameAspectShowsEverything() {
        val crop = CropRegionMath.toCropRect(phoneAspect, phoneAspect, 0f, 0f)
        assertTrue(crop.isFullImage)
    }

    @Test
    fun wideImageCropsItsMiddleColumns() {
        // A landscape 16:9 image on a portrait phone: the frame covers a
        // horizontal band — 0.4615/1.778 = 0.2595 of the image's width,
        // centered, top and bottom whole.
        val crop = CropRegionMath.toCropRect(phoneAspect, 16f / 9f, 0f, 0f)
        val expectedWidth = phoneAspect / (16f / 9f)
        assertEquals((1f - expectedWidth) / 2f, crop.left, 1e-3f)
        assertEquals((1f + expectedWidth) / 2f, crop.right, 1e-3f)
        assertEquals(0f, crop.top, 1e-4f)
        assertEquals(1f, crop.bottom, 1e-4f)
    }

    @Test
    fun tallImageCropsItsMiddleRows() {
        // A 0.4-aspect image in the 0.4615 frame: cover scale is
        // 0.4615/0.4 = 1.1538, so the frame shows 1/1.1538 = 0.8667 of
        // the image's height, centered; the width is whole.
        val crop = CropRegionMath.toCropRect(phoneAspect, 0.4f, 0f, 0f)
        val expectedHeight = 0.4f / phoneAspect
        assertEquals((1f - expectedHeight) / 2f, crop.top, 1e-3f)
        assertEquals((1f + expectedHeight) / 2f, crop.bottom, 1e-3f)
        assertEquals(0f, crop.left, 1e-4f)
        assertEquals(1f, crop.right, 1e-4f)
    }

    @Test
    fun draggingPinsAtTheEdgeNeverCropsOutside() {
        // Dragging the tall image down as far as the gesture can go:
        // the offset clamps to its bound, and the crop pins to the
        // image's top region — always a valid rect inside [0, 1].
        val crop = CropRegionMath.toCropRect(phoneAspect, 0.4f, 0f, 100f)
        assertEquals(0f, crop.top, 1e-4f)
        assertEquals(0.4f / phoneAspect, crop.bottom, 1e-3f)
        assertTrue(crop.left >= 0f && crop.right <= 1f)
        assertTrue(crop.top >= 0f && crop.bottom <= 1f)

        // And up: pins to the bottom region.
        val up = CropRegionMath.toCropRect(phoneAspect, 0.4f, 0f, -100f)
        assertEquals(1f - 0.4f / phoneAspect, up.top, 1e-3f)
        assertEquals(1f, up.bottom, 1e-4f)
    }

    @Test
    fun horizontalDragSlidesTheWindowWithinTheImage() {
        // The wide image dragged one full frame-width to the right: the
        // window slides toward the image's left edge, by exactly one
        // frame-width's worth of image fraction.
        val centered = CropRegionMath.toCropRect(phoneAspect, 16f / 9f, 0f, 0f)
        val dragged = CropRegionMath.toCropRect(phoneAspect, 16f / 9f, 1f, 0f)
        val slide = phoneAspect / (16f / 9f)
        assertEquals(centered.left - slide, dragged.left, 1e-3f)
        assertEquals(centered.right - slide, dragged.right, 1e-3f)
        // Both windows sit inside the image.
        assertTrue(dragged.left >= 0f)
        assertTrue(dragged.right <= 1f)
    }

    private fun assertThrows(block: () -> Unit) {
        try {
            block()
        } catch (expected: IllegalArgumentException) {
            return
        }
        throw AssertionError("expected IllegalArgumentException")
    }
}
