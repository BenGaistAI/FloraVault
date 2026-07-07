package com.example.floravault.ui.plant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.recyclerview.widget.RecyclerView

class RootTimelineDecoration(context: Context) : RecyclerView.ItemDecoration() {

    private val density = context.resources.displayMetrics.density
    private fun dp(dp: Float) = dp * density

    private val tapRootPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(3f)
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#5a3e2b")
    }

    private val branchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#5a3e2b")
    }

    private val nodeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val nodeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
        color = Color.WHITE
    }

    private val headerBulgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#2d4a1e")
    }

    override fun onDraw(canvas: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        val adapter = parent.adapter as? RootTimelineAdapter ?: return
        val items = adapter.getItems()
        if (items.isEmpty() || parent.childCount == 0) return

        val tapRootX = dp(20f)
        val branchEndX = dp(44f)
        val nodeRadius = dp(6f)
        val headerBulgeW = dp(10f)
        val headerBulgeH = dp(16f)

        // Draw straight vertical taproot from top of first child to bottom of last
        val firstChild = parent.getChildAt(0) ?: return
        val lastChild = parent.getChildAt(parent.childCount - 1) ?: return
        canvas.drawLine(
            tapRootX, firstChild.top.toFloat(),
            tapRootX, lastChild.bottom.toFloat(),
            tapRootPaint
        )

        // Draw per-item decorations
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i) ?: continue
            val position = parent.getChildAdapterPosition(child)
            if (position == RecyclerView.NO_POSITION || position >= items.size) continue

            val midY = (child.top + child.bottom) / 2f

            when (val item = items[position]) {
                is RootTimelineAdapter.TimelineItem.Header -> {
                    // Slightly larger oval on the taproot at the header's midpoint
                    canvas.drawOval(
                        tapRootX - headerBulgeW / 2f, midY - headerBulgeH / 2f,
                        tapRootX + headerBulgeW / 2f, midY + headerBulgeH / 2f,
                        headerBulgePaint
                    )
                }
                is RootTimelineAdapter.TimelineItem.Entry -> {
                    // Horizontal branch line from taproot to node position
                    canvas.drawLine(tapRootX, midY, branchEndX, midY, branchPaint)

                    // Colored node circle at branch end
                    nodeFillPaint.color = nodeColorFor(item.log.action)
                    canvas.drawCircle(branchEndX, midY, nodeRadius, nodeFillPaint)
                    canvas.drawCircle(branchEndX, midY, nodeRadius, nodeStrokePaint)
                }
            }
        }
    }

    private fun nodeColorFor(action: String): Int = when {
        action.contains("water", ignoreCase = true) -> Color.parseColor("#4a90d9")
        action.contains("fertil", ignoreCase = true) -> Color.parseColor("#4a9e6a")
        action.startsWith("Health Check") -> Color.parseColor("#e8a020")
        action.contains("prun", ignoreCase = true) ||
            action.contains("repot", ignoreCase = true) -> Color.parseColor("#8b6040")
        else -> Color.parseColor("#888888")
    }
}
