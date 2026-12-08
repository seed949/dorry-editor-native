package com.dorry.videoeditor.audio

import android.os.Handler
import android.os.Looper
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import java.io.File

// ---------------------------------------------------------------------------
// Auto caption dari deteksi jeda suara v1.3.0 (gratis/offline — lawan
// CapCut Pro berbayar). ffmpeg silencedetect (ffmpeg-kit sudah ada di
// app) menandai segmen bicara di file audio; tiap segmen jadi 1 item
// caption di timeline dengan teks placeholder "[isi teks N]" yang
// tinggal diedit user di panel Teks. INI BUKAN transkripsi kata-per-kata:
// tidak ada pengenal suara di HP — yang dideteksi hanya "ada suara di
// sini", isinya user yang tulis. Jangan klaim lain di UI/release notes.
// ---------------------------------------------------------------------------

object SilenceCaption {

    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * Deteksi segmen bicara di [file] (durasi total [durationSec]).
     * Callback di thread utama: null = ffmpeg gagal, list kosong =
     * tidak ada segmen bicara yang cukup panjang.
     */
    fun detectSegments(
        file: File,
        durationSec: Double,
        onDone: (List<Pair<Double, Double>>?) -> Unit
    ) {
        val args = arrayOf(
            "-i", file.absolutePath,
            "-vn",
            "-af", "silencedetect=noise=-35dB:d=0.4",
            "-f", "null", "-"
        )
        FFmpegKit.executeWithArgumentsAsync(args) { session ->
            val result: List<Pair<Double, Double>>? =
                if (!ReturnCode.isSuccess(session.returnCode)) {
                    null
                } else {
                    parseSegments(session.output ?: "", durationSec)
                }
            mainHandler.post { onDone(result) }
        }
    }

    /** Ubah log silencedetect jadi daftar segmen bicara (start, end). */
    fun parseSegments(log: String, durationSec: Double): List<Pair<Double, Double>> {
        val startRe = Regex("""silence_start:\s*([0-9.]+)""")
        val endRe = Regex("""silence_end:\s*([0-9.]+)""")
        val silences = mutableListOf<Pair<Double, Double>>()
        var pendingStart: Double? = null
        for (line in log.lines()) {
            startRe.find(line)?.let {
                pendingStart = it.groupValues[1].toDoubleOrNull()
            }
            endRe.find(line)?.let {
                val s = pendingStart
                val e = it.groupValues[1].toDoubleOrNull()
                if (s != null && e != null && e > s) silences.add(s to e)
                pendingStart = null
            }
        }
        // Sunyi di akhir tanpa silence_end (audio habis di tengah sunyi).
        pendingStart?.let { s ->
            if (durationSec > s) silences.add(s to durationSec)
        }
        val dur = durationSec.coerceAtLeast(0.0)
        if (dur <= 0.0) return emptyList()
        // Segmen bicara = celah di antara sunyi.
        val speech = mutableListOf<Pair<Double, Double>>()
        var cursor = 0.0
        for ((s, e) in silences.sortedBy { it.first }) {
            if (s > cursor) speech.add(cursor to s)
            if (e > cursor) cursor = e
        }
        if (cursor < dur) speech.add(cursor to dur)
        // Buang segmen terlalu pendek (< 0,3 dtk, biasanya bunyi ketukan).
        val kept = speech.filter { (s, e) -> e - s >= 0.3 }.toMutableList()
        // Gabung segmen yang jedanya < 0,4 dtk (satu kalimat terpotong).
        val merged = mutableListOf<Pair<Double, Double>>()
        for (seg in kept) {
            val last = merged.lastOrNull()
            if (last != null && seg.first - last.second < 0.4) {
                merged[merged.size - 1] = last.first to seg.second
            } else {
                merged.add(seg)
            }
        }
        // Batas aman: jangan penuhi timeline dengan ratusan caption.
        return merged.take(200)
    }
}
