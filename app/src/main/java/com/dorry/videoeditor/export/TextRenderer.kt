package com.dorry.videoeditor.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import java.io.File
import java.io.FileOutputStream
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// Render teks menjadi PNG transparan (seperti versi web yang memakai canvas).
// drawtext ffmpeg sengaja TIDAK dipakai: rawan karakter '%' / '\'' dan
// butuh font yang tidak dibawa ffmpeg-kit. PNG di-overlay lewat filter
// overlay, posisinya diatur graph (pos / keyframe).
// ---------------------------------------------------------------------------

object TextRenderer {

    /**
     * Render teks ke PNG ketat (bounding box + padding).
     * @param text teks pengguna (boleh multi-baris dengan \n)
     * @param sizePx ukuran font dalam px
     * @param color warna isi huruf (ARGB)
     * @param maxWidth lebar maksimum PNG (px) — teks dibungkus kata per kata
     * @return file PNG + ukuran (w, h) px
     */
    fun render(text: String, sizePx: Float, color: Int, maxWidth: Int, outFile: File): TextPng {
        val clean = text.ifBlank { " " }
        val paintFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = sizePx
            typeface = Typeface.DEFAULT_BOLD
            style = Paint.Style.FILL
            textAlign = Paint.Align.LEFT
        }
        val paintStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.BLACK
            textSize = sizePx
            typeface = Typeface.DEFAULT_BOLD
            style = Paint.Style.STROKE
            strokeWidth = sizePx * 0.14f
            strokeJoin = Paint.Join.ROUND
            textAlign = Paint.Align.LEFT
        }

        // Bungkus kata supaya muat dalam maxWidth.
        val lines = mutableListOf<String>()
        for (raw in clean.split("\n")) {
            var line = ""
            for (word in raw.split(" ")) {
                val trial = if (line.isEmpty()) word else "$line $word"
                if (paintFill.measureText(trial) <= maxWidth || line.isEmpty()) {
                    line = trial
                } else {
                    lines.add(line)
                    line = word
                }
            }
            lines.add(line)
        }

        val lineHeight = (paintFill.fontMetrics.descent - paintFill.fontMetrics.ascent) * 1.15f
        val textW = lines.maxOfOrNull { paintFill.measureText(it) } ?: 1f
        val pad = (sizePx * 0.25f).roundToInt() + 4
        val w = (textW + pad * 2).roundToInt().coerceAtLeast(2)
        val h = (lineHeight * lines.size + pad * 2).roundToInt().coerceAtLeast(2)

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        var y = pad - paintFill.fontMetrics.ascent
        for (line in lines) {
            val lineW = paintFill.measureText(line)
            val x = (w - lineW) / 2f
            canvas.drawText(line, x, y, paintStroke)
            canvas.drawText(line, x, y, paintFill)
            y += lineHeight
        }
        FileOutputStream(outFile).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        return TextPng(outFile.absolutePath, w, h)
    }
}
