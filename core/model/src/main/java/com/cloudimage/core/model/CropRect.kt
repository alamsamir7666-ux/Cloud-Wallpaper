package com.cloudimage.core.model

import kotlin.math.maxOf

/**
 * UI-audit R18: the crop rectangle the apply path hands the system —
 * the region of the full image the user chose in the crop preview,
 * normalized to the image's own pixel space so no screen density or
 * display size leaks into what [android.app.WallpaperManager] receives.
 *
 * [left]/[top]/[right]/[bottom] are fractions of the image's width and
 * height, in [0, 1], with (left, top) the region's top-left corner — the
 * same convention Android's `Rect` uses for pixel-space rectangles.
 */
data class CropRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    init {
        require(left in 0f..1f && right in 0f..1f && left <= right) {
            "left/right must be fractions in [0, 1] with left <= right (got $left, $right)"
        }
        require(top in 0f..1f && bottom in 0f..1f && top <= bottom) {
            "top/bottom must be fractions in [0, 1] with top <= bottom (got $top, $bottom)"
        }
    }

    /** The region's width as a fraction of the image's width. */
    val widthFraction: Float get() = right - left

    /** The region's height as a fraction of the image's height. */
    val heightFraction: Float get() = bottom - top

    /** True when the region covers the whole image — the no-crop default. */
    val isFullImage: Boolean get() = left == 0f && top == 0f && right == 1f && bottom == 1f

    companion object {
        /** The whole image — what an apply without a preview means. */
        val FULL = CropRect(left = 0f, top = 0f, right = 1f, bottom = 1f)
    }
}

/**
 * UI-audit R18: the crop preview's geometry, pure and screen-free.
 *
 * The model is the one every system cropper uses: the image stays at the
 * COVER scale — exactly as large as it must be to leave no gap — and the
 * user's drag is CLAMPED to the range where it still covers the frame,
 * so dragging into the edge pins the image there and can never crop
 * outside it. Offsets are fractions of the frame's width/height, signed.
 */
object CropRegionMath {
    /**
     * The cover scale: the frame normalized to (frameAspect, 1) must sit
     * inside the image normalized to (imageAspect · s, s). Height covers
     * from s = 1; width covers from s = frameAspect/imageAspect. The
     * maximum of the two is the scale at which neither axis shows a gap.
     */
    fun coverScale(
        frameAspect: Float,
        imageAspect: Float,
    ): Float = maxOf(1f, frameAspect / imageAspect)

    /**
     * Clamps a horizontal drag to the covering range. The image's width is
     * [imageWidth] against the frame's [frameAspect]; the centered
     * position plus the drag must keep the image spanning the frame, so
     * the drag lives in ±(slack / 2) where slack is the width difference.
     */
    fun clampOffsetX(
        frameAspect: Float,
        imageWidth: Float,
        offsetX: Float,
    ): Float {
        val slack = imageWidth - frameAspect
        if (slack <= 0f) return 0f
        val bound = slack / 2f / frameAspect
        return offsetX.coerceIn(-bound, bound)
    }

    /**
     * Clamps a vertical drag the same way, against a frame height of 1
     * (the normalization's unit).
     */
    fun clampOffsetY(
        imageHeight: Float,
        offsetY: Float,
    ): Float {
        val slack = imageHeight - 1f
        if (slack <= 0f) return 0f
        return offsetY.coerceIn(-slack / 2f, slack / 2f)
    }

    /**
     * The crop the current position corresponds to: the frame's window
     * mapped into the image's own fractions. The offsets are clamped
     * first, so the answer is always a valid [CropRect] inside the image.
     */
    fun toCropRect(
        frameAspect: Float,
        imageAspect: Float,
        offsetXFraction: Float,
        offsetYFraction: Float,
    ): CropRect {
        if (frameAspect <= 0f || imageAspect <= 0f) return CropRect.FULL
        val scale = coverScale(frameAspect, imageAspect)
        val imageWidth = imageAspect * scale
        val imageHeight = scale
        val ox = clampOffsetX(frameAspect, imageWidth, offsetXFraction)
        val oy = clampOffsetY(imageHeight, offsetYFraction)

        // The image's top-left corner in frame space: centered + drag.
        val imageLeft = (frameAspect - imageWidth) / 2f + ox * frameAspect
        val imageTop = (1f - imageHeight) / 2f + oy

        // The frame (0, 0, frameAspect, 1) expressed in image fractions.
        val left = (-imageLeft / imageWidth).coerceIn(0f, 1f)
        val top = (-imageTop / imageHeight).coerceIn(0f, 1f)
        val right = (left + frameAspect / imageWidth).coerceAtMost(1f)
        val bottom = (top + 1f / imageHeight).coerceAtMost(1f)
        return CropRect(left = left, top = top, right = right, bottom = bottom)
    }
}
