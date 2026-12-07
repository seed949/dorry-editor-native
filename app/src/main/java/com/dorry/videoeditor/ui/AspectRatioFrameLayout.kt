package com.dorry.videoeditor.ui

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout

/**
 * FrameLayout yang mengunci rasio lebar:tinggi (default 9:16).
 * Mengukur dirinya sebagai kotak TERBESAR berasio itu yang muat di ruang
 * yang diberikan parent (fit-center): video di dalamnya tidak pernah
 * di-stretch/di-squash — sisa ruang jadi black bar (letterbox) di stage
 * hitam di luarnya, persis seperti preview CapCut.
 * Tanpa klip pun frame-nya tetap 9:16 (bukan strip hitam pipih).
 * Rasio mengikuti proyek (Rasio 9:16/16:9/1:1/4:5/3:4) via
 * [setAspectRatioString], dipanggil MainActivity dari refreshPreview().
 */
class AspectRatioFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    /** Rasio lebar / tinggi, mis. 9:16 -> 9f/16f. */
    var aspectRatio: Float = 9f / 16f
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }

    fun setAspectRatio(width: Int, height: Int) {
        if (width > 0 && height > 0) aspectRatio = width.toFloat() / height.toFloat()
    }

    fun setAspectRatioString(ratio: String) {
        val parts = ratio.split(":")
        if (parts.size == 2) {
            val w = parts[0].toIntOrNull()
            val h = parts[1].toIntOrNull()
            if (w != null && h != null) setAspectRatio(w, h)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val availW = MeasureSpec.getSize(widthMeasureSpec)
        val availH = MeasureSpec.getSize(heightMeasureSpec)
        var w = availW
        var h = (w / aspectRatio).toInt()
        if (h > availH) {
            h = availH
            w = (h * aspectRatio).toInt()
        }
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
        )
    }
}
