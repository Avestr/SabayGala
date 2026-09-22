package com.example.sabaygala.ui

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.example.sabaygala.R

/**
 * Custom View to display a graphical elevation profile of a trail.
 * Requirement: Graphical Elevation Profiles (Phase 5)
 */
class ElevationProfileView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var elevations: List<Int> = emptyList()
    private val path = Path()
    private val fillPath = Path()
    
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.forest_green)
        style = Paint.Style.STROKE
        strokeWidth = 6f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.forest_green)
        alpha = 40 // Semi-transparent fill
        style = Paint.Style.FILL
    }

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.LTGRAY
        style = Paint.Style.STROKE
        strokeWidth = 2f
        pathEffect = DashPathEffect(floatArrayOf(10f, 10f), 0f)
    }

    init {
        // Add some dummy data for the Layout Editor Preview
        if (isInEditMode) {
            setElevations(listOf(100, 150, 120, 200, 180, 250, 220))
        }
    }

    fun setElevations(newElevations: List<Int>) {
        this.elevations = newElevations
        invalidate()
    }

    override fun performClick(): Boolean {
        return super.performClick()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (elevations.size < 2) return

        val padding = 40f
        val availableWidth = width - (padding * 2)
        val availableHeight = height - (padding * 2)

        val minEle = elevations.minOrNull() ?: 0
        val maxEle = elevations.maxOrNull() ?: 0
        val eleRange = (maxEle - minEle).coerceAtLeast(1)

        val stepX = availableWidth / (elevations.size - 1)

        path.reset()
        fillPath.reset()

        // Draw horizontal grid lines (top and bottom)
        canvas.drawLine(padding, padding, width - padding, padding, gridPaint)
        canvas.drawLine(padding, height - padding, width - padding, height - padding, gridPaint)

        elevations.forEachIndexed { index, ele ->
            val x = padding + (index * stepX)
            val normalizedEle = (ele - minEle).toFloat() / eleRange
            val y = (height - padding) - (normalizedEle * availableHeight)

            if (index == 0) {
                path.moveTo(x, y)
                fillPath.moveTo(x, height - padding)
                fillPath.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fillPath.lineTo(x, y)
            }

            if (index == elevations.size - 1) {
                fillPath.lineTo(x, height - padding)
                fillPath.close()
            }
        }

        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(path, linePaint)
    }
}
