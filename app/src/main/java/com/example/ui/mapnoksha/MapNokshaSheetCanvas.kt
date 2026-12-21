package com.example.ui.mapnoksha

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import com.example.model.CameraState
import com.example.model.PointFData
import com.example.model.toBengaliDigits
import com.example.ui.theme.SoftCanvasTint
import kotlin.math.min

class SheetViewportBridge {
    var widthPx: Float = 0f
    var heightPx: Float = 0f
    var camera: CameraState = CameraState()

    fun centerImagePoint(): PointFData {
        val safeScale = camera.scale.coerceAtLeast(0.05f)
        return PointFData(
            x = (widthPx / 2f - camera.offsetX) / safeScale,
            y = (heightPx / 2f - camera.offsetY) / safeScale,
        )
    }

    fun fitToBitmap(bitmap: Bitmap): CameraState {
        if (widthPx <= 0f || heightPx <= 0f) return CameraState()
        val scale = min(widthPx / bitmap.width.toFloat(), heightPx / bitmap.height.toFloat()) * 0.94f
        val offsetX = (widthPx - bitmap.width * scale) / 2f
        val offsetY = (heightPx - bitmap.height * scale) / 2f
        return CameraState(scale = scale, offsetX = offsetX, offsetY = offsetY).also {
            camera = it
        }
    }

    fun zoomAtCenter(factor: Float): CameraState {
        val oldScale = camera.scale.coerceAtLeast(0.05f)
        val newScale = (oldScale * factor).coerceIn(0.08f, 20f)
        val ratio = newScale / oldScale
        val cx = widthPx / 2f
        val cy = heightPx / 2f
        val next = CameraState(
            scale = newScale,
            offsetX = cx - (cx - camera.offsetX) * ratio,
            offsetY = cy - (cy - camera.offsetY) * ratio,
        )
        camera = next
        return next
    }
}

@Composable
fun MapNokshaSheetCanvas(
    bitmap: Bitmap,
    points: List<PointFData>,
    pinColorArgb: Int,
    camera: CameraState,
    hasInitialCamera: Boolean,
    bridge: SheetViewportBridge,
    onCameraChanged: (CameraState) -> Unit,
    modifier: Modifier = Modifier,
    paperBackingColor: Int = android.graphics.Color.WHITE,
    hdTile: PdfHdTile? = null,
    onRequestHdTile: ((left: Float, top: Float, right: Float, bottom: Float, desiredW: Float, desiredH: Float) -> Unit)? = null,
) {
    val currentCamera by rememberUpdatedState(camera)
    val currentCallback by rememberUpdatedState(onCameraChanged)
    val currentTileCallback by rememberUpdatedState(onRequestHdTile)
    var localVersion by remember { mutableIntStateOf(0) }
    var viewW by remember { mutableStateOf(0f) }
    var viewH by remember { mutableStateOf(0f) }

    val paperPaint = remember { Paint() }
    val imagePaint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    val tileDstRect = remember { RectF() }
    val tileAlphaAnim = remember { Animatable(1f) }
    LaunchedEffect(hdTile) {
        if (hdTile != null) {
            tileAlphaAnim.snapTo(0f)
            tileAlphaAnim.animateTo(1f, animationSpec = tween(durationMillis = 160))
        } else {
            tileAlphaAnim.snapTo(0f)
        }
    }
    val pinFillPaint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL } }
    val pinStrokePaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = android.graphics.Color.WHITE
        }
    }
    val textPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
    }

    // Request crisp PDF sub-region tile with generous overscan so panning feels seamless
    LaunchedEffect(camera, viewW, viewH, bitmap) {
        val cb = currentTileCallback ?: return@LaunchedEffect
        if (viewW <= 0f || viewH <= 0f || camera.scale <= 0.05f) return@LaunchedEffect
        val visLeft = ((0f - camera.offsetX) / camera.scale).coerceIn(0f, bitmap.width.toFloat())
        val visTop = ((0f - camera.offsetY) / camera.scale).coerceIn(0f, bitmap.height.toFloat())
        val visRight = ((viewW - camera.offsetX) / camera.scale).coerceIn(visLeft, bitmap.width.toFloat())
        val visBottom = ((viewH - camera.offsetY) / camera.scale).coerceIn(visTop, bitmap.height.toFloat())
        val padX = (visRight - visLeft) * 0.25f
        val padY = (visBottom - visTop) * 0.25f
        val reqLeft = (visLeft - padX).coerceAtLeast(0f)
        val reqTop = (visTop - padY).coerceAtLeast(0f)
        val reqRight = (visRight + padX).coerceAtMost(bitmap.width.toFloat())
        val reqBottom = (visBottom + padY).coerceAtMost(bitmap.height.toFloat())
        val desiredW = ((reqRight - reqLeft) * camera.scale).coerceAtLeast(64f)
        val desiredH = ((reqBottom - reqTop) * camera.scale).coerceAtLeast(64f)
        cb(reqLeft, reqTop, reqRight, reqBottom, desiredW, desiredH)
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(SoftCanvasTint)
            .onSizeChanged { size ->
                viewW = size.width.toFloat()
                viewH = size.height.toFloat()
                bridge.widthPx = viewW
                bridge.heightPx = viewH
                if (!hasInitialCamera && viewW > 0f && viewH > 0f) {
                    val fitted = bridge.fitToBitmap(bitmap)
                    currentCallback(fitted)
                    localVersion++
                }
            }
            .pointerInput(bitmap) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val old = bridge.camera
                    val newScale = (old.scale * zoom).coerceIn(0.08f, 20f)
                    val ratio = newScale / old.scale.coerceAtLeast(0.05f)
                    val next = CameraState(
                        scale = newScale,
                        offsetX = centroid.x - (centroid.x - old.offsetX) * ratio + pan.x,
                        offsetY = centroid.y - (centroid.y - old.offsetY) * ratio + pan.y,
                    )
                    bridge.camera = next
                    currentCallback(next)
                    localVersion++
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cam = currentCamera
            bridge.camera = cam
            @Suppress("UNUSED_EXPRESSION")
            localVersion

            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                nc.save()
                nc.translate(cam.offsetX, cam.offsetY)
                nc.scale(cam.scale, cam.scale)
                nc.drawColor(android.graphics.Color.TRANSPARENT)

                // Draw paper backing behind transparent ink so lines pop cleanly
                paperPaint.color = paperBackingColor
                nc.drawRect(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat(), paperPaint)

                if (hdTile != null) {
                    tileDstRect.set(hdTile.baseLeft, hdTile.baseTop, hdTile.baseRight, hdTile.baseBottom)
                    val fade = tileAlphaAnim.value
                    if (fade < 0.99f) {
                        imagePaint.alpha = 255
                        nc.drawBitmap(bitmap, 0f, 0f, imagePaint)
                        imagePaint.alpha = (fade * 255f).toInt().coerceIn(0, 255)
                        nc.drawBitmap(hdTile.bitmap, null, tileDstRect, imagePaint)
                        imagePaint.alpha = 255
                    } else {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            nc.save()
                            nc.clipOutRect(tileDstRect)
                            nc.drawBitmap(bitmap, 0f, 0f, imagePaint)
                            nc.restore()
                        } else {
                            nc.drawBitmap(bitmap, 0f, 0f, imagePaint)
                        }
                        imagePaint.alpha = 255
                        nc.drawBitmap(hdTile.bitmap, null, tileDstRect, imagePaint)
                    }
                } else {
                    imagePaint.alpha = 255
                    nc.drawBitmap(bitmap, 0f, 0f, imagePaint)
                }
                nc.restore()

                val radius = 12.dp.toPx()
                pinStrokePaint.strokeWidth = 2.2.dp.toPx()
                textPaint.textSize = 11.5.dp.toPx()
                val textOffset = (textPaint.descent() + textPaint.ascent()) / 2f

                points.forEachIndexed { idx, pt ->
                    val sx = pt.x * cam.scale + cam.offsetX
                    val sy = pt.y * cam.scale + cam.offsetY
                    pinFillPaint.color = pinColorArgb
                    nc.drawCircle(sx, sy, radius, pinFillPaint)
                    nc.drawCircle(sx, sy, radius, pinStrokePaint)
                    nc.drawText(toBengaliDigits(idx + 1), sx, sy - textOffset, textPaint)
                }
            }
        }
    }
}
