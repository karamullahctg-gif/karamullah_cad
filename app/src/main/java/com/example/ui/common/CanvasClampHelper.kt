package com.example.ui.common

/**
 * Shared canvas viewport pan-offset clamp helper so image-based CAD tools
 * keep a comfortable margin of the sheet visible while panning.
 */
object CanvasClampHelper {

    fun clampPanOffset(
        rawOffsetX: Float,
        rawOffsetY: Float,
        imageW: Float,
        imageH: Float,
        scale: Float,
        viewW: Float,
        viewH: Float,
    ): Pair<Float, Float> {
        val scaledW = imageW * scale
        val scaledH = imageH * scale
        val marginX = minOf(viewW * 0.28f, scaledW * 0.35f)
        val marginY = minOf(viewH * 0.28f, scaledH * 0.35f)
        val minX = viewW - marginX - scaledW
        val maxX = marginX
        val minY = viewH - marginY - scaledH
        val maxY = marginY
        val clampedX = if (minX <= maxX) rawOffsetX.coerceIn(minX, maxX) else (viewW - scaledW) * 0.5f
        val clampedY = if (minY <= maxY) rawOffsetY.coerceIn(minY, maxY) else (viewH - scaledH) * 0.5f
        return clampedX to clampedY
    }
}
