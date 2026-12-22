package com.example.ui.components

import android.graphics.BlendMode
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.model.CameraState
import com.example.model.CropRegionData
import com.example.model.MapLayer
import kotlin.math.hypot

internal class MapCanvasPaints(
    val bitmapPaint: Paint,
    val overlayPaint: Paint,
    val badgeTextPaint: Paint,
    val badgeFillPaint: Paint,
    val badgeStrokePaint: Paint,
    val drawMatrix: Matrix,
    val worldToScreenMatrix: Matrix,
    val m2ToScreenMatrix: Matrix,
    val tileSrcRect: RectF,
    val tileDstRect: RectF,
    val whiteMaskPaint: Paint,
    val measureFillPaint: Paint,
    val measureStrokePaint: Paint,
    val measureHaloPaint: Paint,
    val measureDashPaint: Paint,
    val measureLabelTextPaint: Paint,
    val measureLabelBgPaint: Paint,
    val measurePath: Path,
)

@Composable
internal fun rememberMapCanvasPaints(density: Density): MapCanvasPaints {
    val bitmapPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    }
    val overlayPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                blendMode = BlendMode.MULTIPLY
            } else {
                xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_OVER)
            }
        }
    }
    val badgeTextPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = with(density) { 12.dp.toPx() }
            isFakeBoldText = true
        }
    }
    val badgeFillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val badgeStrokePaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = android.graphics.Color.WHITE
            strokeWidth = with(density) { 2.dp.toPx() }
        }
    }
    val drawMatrix = remember { Matrix() }
    val worldToScreenMatrix = remember { Matrix() }
    val m2ToScreenMatrix = remember { Matrix() }
    val tileSrcRect = remember { RectF() }
    val tileDstRect = remember { RectF() }
    val whiteMaskPaint = remember {
        Paint().apply {
            color = android.graphics.Color.WHITE
            style = Paint.Style.FILL
        }
    }
    val measureFillPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x2E008F63
            style = Paint.Style.FILL
        }
    }
    val measureStrokePaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF008F63.toInt()
            style = Paint.Style.STROKE
            strokeWidth = with(density) { 2.8.dp.toPx() }
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }
    val measureHaloPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xDDFDFDFD.toInt()
            style = Paint.Style.STROKE
            strokeWidth = with(density) { 5.2.dp.toPx() }
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }
    val measureDashPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF0A2447.toInt()
            style = Paint.Style.STROKE
            strokeWidth = with(density) { 2.0.dp.toPx() }
            pathEffect = DashPathEffect(floatArrayOf(with(density) { 6.dp.toPx() }, with(density) { 5.dp.toPx() }), 0f)
        }
    }
    val measureLabelTextPaint = remember(density) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = with(density) { 11.5.dp.toPx() }
            isFakeBoldText = true
        }
    }
    val measureLabelBgPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xE60A2447.toInt()
            style = Paint.Style.FILL
        }
    }
    val measurePath = remember { Path() }
    return remember(density) {
        MapCanvasPaints(
            bitmapPaint = bitmapPaint,
            overlayPaint = overlayPaint,
            badgeTextPaint = badgeTextPaint,
            badgeFillPaint = badgeFillPaint,
            badgeStrokePaint = badgeStrokePaint,
            drawMatrix = drawMatrix,
            worldToScreenMatrix = worldToScreenMatrix,
            m2ToScreenMatrix = m2ToScreenMatrix,
            tileSrcRect = tileSrcRect,
            tileDstRect = tileDstRect,
            whiteMaskPaint = whiteMaskPaint,
            measureFillPaint = measureFillPaint,
            measureStrokePaint = measureStrokePaint,
            measureHaloPaint = measureHaloPaint,
            measureDashPaint = measureDashPaint,
            measureLabelTextPaint = measureLabelTextPaint,
            measureLabelBgPaint = measureLabelBgPaint,
            measurePath = measurePath,
        )
    }
}

internal fun computeCanvasFitScale(vw: Float, vh: Float, ref: MapLayer): Float {
    return if (ref.width > 0 && vw > 1f && vh > 1f) {
        minOf(vw / ref.width.toFloat(), vh / ref.height.toFloat())
    } else 0.5f
}

internal fun clampCanvasOffsets(cam: CameraState, vw: Float, vh: Float, ref: MapLayer): CameraState {
    if (vw <= 1f || vh <= 1f || ref.width <= 0 || ref.height <= 0) return cam
    val maxX = ref.width * cam.scale * 0.55f + vw * 0.35f
    val maxY = ref.height * cam.scale * 0.55f + vh * 0.35f
    return cam.copy(
        offsetX = cam.offsetX.coerceIn(-maxX, maxX),
        offsetY = cam.offsetY.coerceIn(-maxY, maxY),
    )
}

internal fun hitTestCropHandle(
    crop: CropRegionData,
    cam: CameraState,
    baseW: Float,
    baseH: Float,
    viewCenterX: Float,
    viewCenterY: Float,
    downX: Float,
    downY: Float,
    hitRadiusPx: Float,
): Int {
    val sL = (crop.left - baseW / 2f) * cam.scale + viewCenterX + cam.offsetX
    val sT = (crop.top - baseH / 2f) * cam.scale + viewCenterY + cam.offsetY
    val sR = (crop.right - baseW / 2f) * cam.scale + viewCenterX + cam.offsetX
    val sB = (crop.bottom - baseH / 2f) * cam.scale + viewCenterY + cam.offsetY
    return when {
        hypot(downX - sL, downY - sT) <= hitRadiusPx -> 0
        hypot(downX - sR, downY - sT) <= hitRadiusPx -> 1
        hypot(downX - sR, downY - sB) <= hitRadiusPx -> 2
        hypot(downX - sL, downY - sB) <= hitRadiusPx -> 3
        downX in sL..sR && downY in sT..sB -> 4
        else -> -1
    }
}

internal fun applyCropDragDelta(
    current: CropRegionData,
    handle: Int,
    dScreenX: Float,
    dScreenY: Float,
    scale: Float,
    baseW: Float,
    baseH: Float,
    minPx: Float,
): CropRegionData {
    val s = scale.coerceAtLeast(0.01f)
    val dxBase = dScreenX / s
    val dyBase = dScreenY / s
    val minBase = (minPx / s).coerceIn(12f, minOf(baseW, baseH) * 0.5f)
    return when (handle) {
        0 -> current.copy(
            left = (current.left + dxBase).coerceIn(0f, current.right - minBase),
            top = (current.top + dyBase).coerceIn(0f, current.bottom - minBase),
        )
        1 -> current.copy(
            right = (current.right + dxBase).coerceIn(current.left + minBase, baseW),
            top = (current.top + dyBase).coerceIn(0f, current.bottom - minBase),
        )
        2 -> current.copy(
            right = (current.right + dxBase).coerceIn(current.left + minBase, baseW),
            bottom = (current.bottom + dyBase).coerceIn(current.top + minBase, baseH),
        )
        3 -> current.copy(
            left = (current.left + dxBase).coerceIn(0f, current.right - minBase),
            bottom = (current.bottom + dyBase).coerceIn(current.top + minBase, baseH),
        )
        else -> {
            val w = current.right - current.left
            val h = current.bottom - current.top
            val nLeft = (current.left + dxBase).coerceIn(0f, (baseW - w).coerceAtLeast(0f))
            val nTop = (current.top + dyBase).coerceIn(0f, (baseH - h).coerceAtLeast(0f))
            CropRegionData(nLeft, nTop, nLeft + w, nTop + h)
        }
    }
}
