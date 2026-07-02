package com.example.floravault.ui

import android.view.View
import androidx.viewpager2.widget.ViewPager2
import kotlin.math.abs

class ZoomOutPageTransformer : ViewPager2.PageTransformer {

    override fun transformPage(view: View, position: Float) {
        val minScale = 0.85f
        val minAlpha = 0.5f
        view.apply {
            when {
                position < -1 || position > 1 -> alpha = minAlpha
                position <= 0f -> {
                    alpha = 1f
                    scaleX = 1f
                    scaleY = 1f
                }
                position <= 1f -> {
                    val scaleFactor = minScale + (1 - minScale) * (1 - abs(position))
                    scaleX = scaleFactor
                    scaleY = scaleFactor
                    alpha = minAlpha + scaleFactor * (1 - minAlpha)
                }
            }
        }
    }
}
