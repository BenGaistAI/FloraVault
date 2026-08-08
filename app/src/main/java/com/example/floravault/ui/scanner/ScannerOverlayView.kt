package com.example.floravault.ui.scanner

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator

class ScannerOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val dp = resources.displayMetrics.density

    private val overlayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x99000000.toInt()
    }

    private val clearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    }

    private val cornerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF4CAF50.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 4f * dp
        strokeCap = Paint.Cap.ROUND
    }

    private val scanLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x9933CC55.toInt()
    }

    private val viewfinderRect = RectF()
    private val cornerLength = 36f * dp
    private val cornerRadius = 16f * dp

    private var scanLineY = 0f

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2200
        repeatCount = ValueAnimator.INFINITE
        repeatMode = ValueAnimator.REVERSE
        interpolator = LinearInterpolator()
        addUpdateListener { v ->
            if (!viewfinderRect.isEmpty) {
                scanLineY = viewfinderRect.top + viewfinderRect.height() * v.animatedFraction
                invalidate()
            }
        }
    }

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val size = minOf(w, h) * 0.78f
        val cx = w / 2f
        val cy = h * 0.42f
        viewfinderRect.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f)
        scanLineY = viewfinderRect.top
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), overlayPaint)
        canvas.drawRoundRect(viewfinderRect, cornerRadius, cornerRadius, clearPaint)
        drawCorners(canvas)
        drawScanLine(canvas)
    }

    private fun drawCorners(canvas: Canvas) {
        val l = viewfinderRect.left
        val t = viewfinderRect.top
        val r = viewfinderRect.right
        val b = viewfinderRect.bottom
        val cl = cornerLength
        canvas.drawLine(l, t + cl, l, t, cornerPaint)
        canvas.drawLine(l, t, l + cl, t, cornerPaint)
        canvas.drawLine(r - cl, t, r, t, cornerPaint)
        canvas.drawLine(r, t, r, t + cl, cornerPaint)
        canvas.drawLine(l, b - cl, l, b, cornerPaint)
        canvas.drawLine(l, b, l + cl, b, cornerPaint)
        canvas.drawLine(r - cl, b, r, b, cornerPaint)
        canvas.drawLine(r, b, r, b - cl, cornerPaint)
    }

    private fun drawScanLine(canvas: Canvas) {
        if (viewfinderRect.isEmpty) return
        val lh = 4f * dp
        val clampedY = scanLineY.coerceIn(viewfinderRect.top, viewfinderRect.bottom)
        canvas.save()
        canvas.clipRect(viewfinderRect)
        canvas.drawRect(viewfinderRect.left, clampedY - lh, viewfinderRect.right, clampedY + lh, scanLinePaint)
        canvas.restore()
    }

    fun setAccentColor(color: Int) {
        cornerPaint.color = color
        scanLinePaint.color = (color and 0x00FFFFFF) or (0x99 shl 24)
        invalidate()
    }

    fun startScanning() {
        if (!animator.isRunning) animator.start()
    }

    fun pauseScanning() {
        if (animator.isRunning) animator.pause()
    }

    fun resumeScanning() {
        if (animator.isPaused) animator.resume()
        else if (!animator.isRunning) animator.start()
    }

    fun getViewfinderRect(): RectF = RectF(viewfinderRect)

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        animator.cancel()
    }
}
