package com.dorry.videoeditor.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.AttributeSet
import android.view.View
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max

// ---------------------------------------------------------------------------
// WaveformView v1.3.0: bentuk gelombang audio di timeline (ala CapCut —
// pengguna melihat beat & bisa potong mengikuti irama). Decode offline
// dengan MediaExtractor + MediaCodec (tanpa dependensi baru, tanpa
// internet): file audio di-decode jadi PCM 16-bit lalu diringkas jadi
// 160 bucket amplitudo maksimum. Hasil di-cache per file supaya decode
// hanya sekali. Kalau decode gagal (format aneh), tampil garis datar.
// ---------------------------------------------------------------------------

class WaveformView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var peaks: FloatArray? = null
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#7FD4FF")
        style = Paint.Style.FILL
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3A4750")
        strokeWidth = 2f
    }

    fun setPeaks(p: FloatArray?) {
        peaks = p
        invalidate()
    }

    /** Minta gambar gelombang untuk [file]; decode jalan di thread latar. */
    fun setAudioFile(file: File) {
        val cached = WaveformCache.get(file)
        if (cached != null) {
            setPeaks(cached)
            return
        }
        setPeaks(null)
        WaveformCache.loadAsync(file) { p ->
            if (p != null) post { setPeaks(p) }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val p = peaks
        if (p == null || p.isEmpty() || w <= 0 || h <= 0) {
            canvas.drawLine(0f, h / 2, w, h / 2, linePaint)
            return
        }
        val n = p.size
        val barW = w / n
        for (i in p.indices) {
            val amp = p[i].coerceIn(0.03f, 1f)
            val bh = amp * h
            val top = (h - bh) / 2
            canvas.drawRect(
                i * barW + 1f, top, (i + 1) * barW - 1f, top + bh, barPaint
            )
        }
    }
}

object WaveformCache {
    private const val BUCKETS = 160
    private val cache = HashMap<String, FloatArray>()
    private val decoding = HashSet<String>()

    fun get(file: File): FloatArray? = synchronized(cache) { cache[file.absolutePath] }

    fun loadAsync(file: File, onDone: (FloatArray?) -> Unit) {
        val key = file.absolutePath
        synchronized(decoding) {
            if (key in decoding) return
            decoding.add(key)
        }
        Thread {
            val peaks = try {
                decode(file)
            } catch (_: Exception) {
                null
            }
            if (peaks != null) synchronized(cache) { cache[key] = peaks }
            synchronized(decoding) { decoding.remove(key) }
            onDone(peaks)
        }.start()
    }

    /**
     * Decode audio jadi PCM dan ringkas jadi [BUCKETS] amplitudo maksimum.
     * Dibatasi iterasi supaya file rusak/panjang tidak menggantung thread.
     */
    private fun decode(file: File): FloatArray? {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
        } catch (_: Exception) {
            return null
        }
        var trackIdx = -1
        var format: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
                trackIdx = i
                format = f
                break
            }
        }
        if (trackIdx < 0 || format == null) {
            extractor.release()
            return null
        }
        val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
        val sampleRate = try {
            format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        } catch (_: Exception) {
            44100
        }
        val channelCount = try {
            format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        } catch (_: Exception) {
            1
        }.coerceAtLeast(1)
        val durationUs = try {
            format.getLong(MediaFormat.KEY_DURATION)
        } catch (_: Exception) {
            0L
        }
        if (durationUs <= 0) {
            extractor.release()
            return null
        }
        val totalSamples = max(1L, durationUs * sampleRate / 1_000_000)
        val buckets = FloatArray(BUCKETS)
        val codec = MediaCodec.createDecoderByType(mime)
        try {
            extractor.selectTrack(trackIdx)
            codec.configure(format, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var inputEos = false
            var outputEos = false
            var samplePos = 0L
            var guard = 0
            while (!outputEos && guard++ < 20_000) {
                if (!inputEos) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx) ?: continue
                        val read = extractor.readSampleData(inBuf, 0)
                        if (read < 0) {
                            codec.queueInputBuffer(
                                inIdx, 0, 0, 0,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputEos = true
                        } else {
                            codec.queueInputBuffer(
                                inIdx, 0, read, extractor.sampleTime, 0
                            )
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            val shorts = outBuf.order(ByteOrder.LITTLE_ENDIAN)
                                .asShortBuffer()
                            val frames = info.size / 2 / channelCount
                            val base = info.offset / 2
                            for (f in 0 until frames) {
                                val s = shorts.get(base + f * channelCount)
                                val amp = abs(s.toInt()) / 32768f
                                val b = ((samplePos * BUCKETS) / totalSamples)
                                    .toInt().coerceIn(0, BUCKETS - 1)
                                if (amp > buckets[b]) buckets[b] = amp
                                samplePos++
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            outputEos = true
                        }
                    }
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {}
                    outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (inputEos) {
                            // Tidak ada output lagi setelah EOS masuk.
                            Thread.sleep(5)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            return null
        } finally {
            try {
                codec.stop()
            } catch (_: Exception) {
            }
            try {
                codec.release()
            } catch (_: Exception) {
            }
            extractor.release()
        }
        // Normalisasi supaya gelombang selalu terlihat (file pelan tetap
        // kebaca bentuknya), tapi jangan nol-kan file yang memang sunyi.
        val peak = buckets.maxOrNull() ?: 0f
        if (peak <= 0.001f) return buckets
        for (i in buckets.indices) buckets[i] = (buckets[i] / peak).coerceIn(0f, 1f)
        return buckets
    }
}
