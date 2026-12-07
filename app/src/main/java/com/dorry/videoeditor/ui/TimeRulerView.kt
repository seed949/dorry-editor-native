package com.dorry.videoeditor.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.dorry.videoeditor.R
import java.util.Locale
import kotlin.math.max

/**
 * Ruler waktu ala CapCut di atas timeline: penanda detik membentang
 * mengikuti scroll timeline (skala sama dengan lebar klip: 26dp/detik),
 * dan bisa disentuh/digeser untuk scrub (pindah playhead).
 * [onSeek] dipanggil saat pengguna menyentuh/menggeser ruler.
 */
class TimeRulerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onSeek: ((Double) -> Unit)? = null

    private var totalSec: Double = 0.0
    private var scrollOffsetPx: Int = 0
    private val density = resources.displayMetrics.density
    private val pxPerSec = 26f * density
    private val startPadPx = 8f * density

    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.muted)
        strokeWidth = 1f * density
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.muted)
        textSize = 10f * density
    }
    private val linePaint = Paint().apply {
        color = context.getColor(R.color.border)
        strokeWidth = 1f * density
    }

    fun setTotalDuration(sec: Double) {
        if (totalSec != sec) {
            totalSec = sec
            invalidate()
        }
    }

    fun setScrollOffset(px: Int) {
        if (scrollOffsetPx != px) {
            scrollOffsetPx = px
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val h = height.toFloat()
        canvas.drawLine(0f, h - 1f, width.toFloat(), h - 1f, linePaint)
        if (totalSec <= 0) return
        val step = when {
            totalSec <= 30 -> 1
            totalSec <= 120 -> 5
            else -> 10
        }
        var t = 0
        while (t <= totalSec) {
            val x = startPadPx + t * pxPerSec - scrollOffsetPx
            if (x >= -20 && x <= width + 20) {
                canvas.drawLine(x, h - 12f * density, x, h - 2f * density, tickPaint)
                canvas.drawText(fmt(t.toDouble()), x + 3f * density, 11f * density, textPaint)
            }
            t += step
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (totalSec <= 0) return false
        when (event.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val sec = ((event.x - startPadPx + scrollOffsetPx) / pxPerSec).toDouble()
                    .coerceIn(0.0, max(0.0, totalSec))
                onSeek?.invoke(sec)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun fmt(sec: Double): String {
        val s = sec.toInt()
        return "${s / 60}:${String.format(Locale.US, "%02d", s % 60)}"
    }
}
