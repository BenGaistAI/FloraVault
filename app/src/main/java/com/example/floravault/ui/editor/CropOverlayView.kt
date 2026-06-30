package com.example.floravault.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.widget.ImageView
import kotlin.math.abs

class CropOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val dp = resources.displayMetrics.density

    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xBB000000.toInt()
        style = Paint.Style.FILL
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * dp
    }

    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 3f * dp
        strokeCap = Paint.Cap.ROUND
    }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x55FFFFFF.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 0.8f * dp
    }

    private val overlayPath = Path()
    private val cropRect = RectF()
    private var imageBounds = RectF()

    private val handleLen = 22f * dp
    private val touchSlop = 28f * dp
    private val minSize = 60f * dp

    private var activeHandle = NONE
    private var lastX = 0f
    private var lastY = 0f

    fun setImageBounds(bounds: RectF) {
        imageBounds.set(bounds)
        cropRect.set(bounds)
        invalidate()
    }

    fun getCropRectInImageCoords(imageView: ImageView): Rect {
        val bmp = (imageView.drawable as? BitmapDrawable)?.bitmap ?: return Rect()
        val matrix = Matrix()
        imageView.imageMatrix?.let { matrix.set(it) }

        val imageRect = RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat())
        matrix.mapRect(imageRect)

        if (imageRect.width() == 0f || imageRect.height() == 0f) return Rect()

        val scaleX = bmp.width / imageRect.width()
        val scaleY = bmp.height / imageRect.height()

        val left = ((cropRect.left - imageRect.left) * scaleX).toInt().coerceIn(0, bmp.width)
        val top = ((cropRect.top - imageRect.top) * scaleY).toInt().coerceIn(0, bmp.height)
        val right = ((cropRect.right - imageRect.left) * scaleX).toInt().coerceIn(0, bmp.width)
        val bottom = ((cropRect.bottom - imageRect.top) * scaleY).toInt().coerceIn(0, bmp.height)

        return if (right > left && bottom > top) Rect(left, top, right, bottom) else Rect()
    }

    override fun onDraw(canvas: Canvas) {
        if (cropRect.isEmpty) return

        // Dark overlay outside crop rect using even-odd fill rule
        overlayPath.rewind()
        overlayPath.addRect(0f, 0f, width.toFloat(), height.toFloat(), Path.Direction.CW)
        overlayPath.addRect(cropRect, Path.Direction.CCW)
        overlayPath.fillType = Path.FillType.EVEN_ODD
        canvas.drawPath(overlayPath, overlayPaint)

        // Border
        canvas.drawRect(cropRect, borderPaint)

        // Rule-of-thirds grid
        val tx = cropRect.width() / 3f
        val ty = cropRect.height() / 3f
        canvas.drawLine(cropRect.left + tx, cropRect.top, cropRect.left + tx, cropRect.bottom, gridPaint)
        canvas.drawLine(cropRect.left + 2f * tx, cropRect.top, cropRect.left + 2f * tx, cropRect.bottom, gridPaint)
        canvas.drawLine(cropRect.left, cropRect.top + ty, cropRect.right, cropRect.top + ty, gridPaint)
        canvas.drawLine(cropRect.left, cropRect.top + 2f * ty, cropRect.right, cropRect.top + 2f * ty, gridPaint)

        // Corner brackets
        val l = cropRect.left
        val t = cropRect.top
        val r = cropRect.right
        val b = cropRect.bottom
        val h = handleLen
        // top-left
        canvas.drawLine(l, t + h, l, t, handlePaint); canvas.drawLine(l, t, l + h, t, handlePaint)
        // top-right
        canvas.drawLine(r - h, t, r, t, handlePaint); canvas.drawLine(r, t, r, t + h, handlePaint)
        // bottom-left
        canvas.drawLine(l, b - h, l, b, handlePaint); canvas.drawLine(l, b, l + h, b, handlePaint)
        // bottom-right
        canvas.drawLine(r - h, b, r, b, handlePaint); canvas.drawLine(r, b, r, b - h, handlePaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                activeHandle = hitTest(x, y)
                lastX = x
                lastY = y
                return activeHandle != NONE
            }
            MotionEvent.ACTION_MOVE -> {
                if (activeHandle == NONE) return false
                val dx = x - lastX
                val dy = y - lastY
                applyDrag(dx, dy)
                lastX = x
                lastY = y
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activeHandle = NONE
            }
        }
        return false
    }

    private fun hitTest(x: Float, y: Float): Int {
        val ts = touchSlop
        return when {
            abs(x - cropRect.left) < ts && abs(y - cropRect.top) < ts -> TL
            abs(x - cropRect.right) < ts && abs(y - cropRect.top) < ts -> TR
            abs(x - cropRect.left) < ts && abs(y - cropRect.bottom) < ts -> BL
            abs(x - cropRect.right) < ts && abs(y - cropRect.bottom) < ts -> BR
            cropRect.contains(x, y) -> MOVE
            else -> NONE
        }
    }

    private fun applyDrag(dx: Float, dy: Float) {
        val ib = imageBounds
        when (activeHandle) {
            TL -> {
                cropRect.left = (cropRect.left + dx).coerceIn(ib.left, cropRect.right - minSize)
                cropRect.top = (cropRect.top + dy).coerceIn(ib.top, cropRect.bottom - minSize)
            }
            TR -> {
                cropRect.right = (cropRect.right + dx).coerceIn(cropRect.left + minSize, ib.right)
                cropRect.top = (cropRect.top + dy).coerceIn(ib.top, cropRect.bottom - minSize)
            }
            BL -> {
                cropRect.left = (cropRect.left + dx).coerceIn(ib.left, cropRect.right - minSize)
                cropRect.bottom = (cropRect.bottom + dy).coerceIn(cropRect.top + minSize, ib.bottom)
            }
            BR -> {
                cropRect.right = (cropRect.right + dx).coerceIn(cropRect.left + minSize, ib.right)
                cropRect.bottom = (cropRect.bottom + dy).coerceIn(cropRect.top + minSize, ib.bottom)
            }
            MOVE -> {
                val w = cropRect.width()
                val h = cropRect.height()
                val newLeft = (cropRect.left + dx).coerceIn(ib.left, ib.right - w)
                val newTop = (cropRect.top + dy).coerceIn(ib.top, ib.bottom - h)
                cropRect.offsetTo(newLeft, newTop)
            }
        }
    }

    companion object {
        private const val NONE = 0
        private const val TL = 1
        private const val TR = 2
        private const val BL = 3
        private const val BR = 4
        private const val MOVE = 5
    }
}
