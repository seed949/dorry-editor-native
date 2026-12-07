package com.dorry.videoeditor.audio

import android.media.MediaRecorder
import java.io.File

// ---------------------------------------------------------------------------
// Rekam voiceover di dalam aplikasi (MediaRecorder -> file .m4a AAC).
// Butuh izin RECORD_AUDIO (diminta saat tombol rekam ditekan).
// ---------------------------------------------------------------------------

class VoiceRecorder {

    private var recorder: MediaRecorder? = null
    private var outFile: File? = null

    val isRecording: Boolean get() = recorder != null

    fun start(out: File): Boolean {
        return try {
            outFile = out
            val rec = MediaRecorder().apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(128000)
                setOutputFile(out.absolutePath)
                prepare()
                start()
            }
            recorder = rec
            true
        } catch (_: Exception) {
            try { recorder?.release() } catch (_: Exception) {}
            recorder = null
            false
        }
    }

    /** Berhenti dan kembalikan file hasil (null bila gagal). */
    fun stop(): File? {
        val rec = recorder ?: return null
        recorder = null
        return try {
            rec.stop()
            rec.release()
            val f = outFile
            outFile = null
            if (f != null && f.exists() && f.length() > 0) f else null
        } catch (_: Exception) {
            try { rec.release() } catch (_: Exception) {}
            outFile = null
            null
        }
    }

    fun cancel() {
        try { recorder?.release() } catch (_: Exception) {}
        recorder = null
        outFile = null
    }
}
