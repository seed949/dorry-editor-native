package com.dorry.videoeditor.export

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegSession
import com.arthenica.ffmpegkit.ReturnCode
import com.dorry.videoeditor.model.ClipType
import com.dorry.videoeditor.model.Project
import com.dorry.videoeditor.model.ProjectManager
import java.io.File

// ---------------------------------------------------------------------------
// Export MP4 lewat FFmpegKit (prebuilt AAR, tanpa NDK).
// Alur mengikuti versi web: render teks jadi PNG -> bangun filter graph ->
// jalankan ffmpeg async (progress dari statistics) -> kalau gagal karena
// audio, ulangi tanpa jalur audio (fallback yang sudah terbukti di web).
// ---------------------------------------------------------------------------

class Exporter(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var session: FFmpegSession? = null
    @Volatile private var cancelled = false

    val outputFile: File get() = File(context.cacheDir, "dorry-editor-output.mp4")

    fun cancel() {
        cancelled = true
        try {
            session?.let { FFmpegKit.cancel(it.sessionId) } ?: FFmpegKit.cancel()
        } catch (_: Exception) {
        }
    }

    /**
     * Jalankan export. Callback dipanggil di thread utama.
     * @param onProgress persen 0..100
     * @param onDone sukses, file hasil (null bila gagal), pesan error
     */
    fun export(
        project: Project,
        manager: ProjectManager,
        onProgress: (Int) -> Unit,
        onDone: (Boolean, File?, String?) -> Unit
    ) {
        cancelled = false
        Thread {
            try {
                runExport(project, manager, noAudio = false, onProgress, onDone)
            } catch (e: Exception) {
                mainHandler.post { onDone(false, null, e.message ?: "Export gagal") }
            }
        }.start()
    }

    private fun runExport(
        project: Project,
        manager: ProjectManager,
        noAudio: Boolean,
        onProgress: (Int) -> Unit,
        onDone: (Boolean, File?, String?) -> Unit
    ) {
        val dims = FilterGraph.targetDims(project.ratio, project.res)
        val (w, h) = dims

        // 1. Render semua teks jadi PNG (ukuran mengikuti canvas target).
        // Teks beranimasi Ketik (TYPEWRITER) dirender jadi beberapa PNG
        // prefix (maks 20) supaya huruf muncul bertahap saat export;
        // teks lain 1 PNG seperti dulu.
        val textDir = File(context.cacheDir, "texts").apply { mkdirs() }
        val textPngs = project.texts.mapIndexed { k, tx ->
            if (tx.anim == com.dorry.videoeditor.model.TextAnim.TYPEWRITER) {
                renderTypewriterPngs(tx, w, h, textDir, k)
            } else {
                listOf(renderOneTextPng(tx, w, h, textDir, k, 0))
            }
        }

        // 2. Daftar path input sesuai urutan graph: klip, overlay, teks, musik.
        val clipPaths = project.clips.map { manager.mediaFile(it.fileName).absolutePath }
        val overlayPaths = project.overlays.map { manager.mediaFile(it.fileName).absolutePath }
        val musicPaths = project.music.map { manager.mediaFile(it.fileName).absolutePath }
        val hasAudio = project.clips.mapIndexed { i, c ->
            i to (c.type == ClipType.VIDEO && c.hasAudio)
        }.toMap()

        val graph = FilterGraph.buildGraph(
            project, clipPaths, overlayPaths, textPngs, musicPaths, hasAudio, noAudio
        )

        // 3. Susun argv lengkap.
        val argv = mutableListOf<String>()
        project.clips.forEachIndexed { i, clip ->
            argv.addAll(FilterGraph.inputArgsForClip(clip, clipPaths[i]))
        }
        project.overlays.forEachIndexed { k, ov ->
            argv.addAll(FilterGraph.inputArgsForOverlay(ov, overlayPaths[k]))
        }
        textPngs.forEach { pngList ->
            pngList.forEach { png -> argv.addAll(FilterGraph.inputArgsForText(png.path)) }
        }
        musicPaths.forEach { p -> argv.addAll(FilterGraph.inputArgsForMusic(p)) }
        val outArgs = FilterGraph.outputArgs(project, graph.vOut, graph.aOut, outputFile.absolutePath)
        // Ganti placeholder __FILTER__ dengan graph yang sebenarnya.
        val outArgsResolved = outArgs.map { if (it == "__FILTER__") graph.filter else it }
        argv.addAll(outArgsResolved)

        val totalMs = (graph.totalDur * 1000).toLong().coerceAtLeast(1L)

        // Callback statistik per-sesi (bukan global: fork 8.1.7 tidak
        // punya FFmpegKitConfig.disableStatisticsCallback).
        session = FFmpegKit.executeWithArgumentsAsync(
            argv.toTypedArray(),
            { s ->
                val rc = s.returnCode
                when {
                    ReturnCode.isSuccess(rc) -> {
                        mainHandler.post { onProgress(100); onDone(true, outputFile, null) }
                    }
                    ReturnCode.isCancel(rc) || cancelled -> {
                        mainHandler.post { onDone(false, null, "Export dibatalkan") }
                    }
                    !noAudio -> {
                        // Fallback: ulangi tanpa jalur audio (pola versi web).
                        mainHandler.post { onProgress(0) }
                        runExport(project, manager, noAudio = true, onProgress, onDone)
                    }
                    else -> {
                        val err = s.failStackTrace?.take(500)
                            ?: s.output?.takeLast(500)
                            ?: "ffmpeg gagal (kode ${rc?.value})"
                        mainHandler.post { onDone(false, null, err) }
                    }
                }
            },
            null,
            { stats ->
                val p = ((stats.time * 100) / totalMs).toInt().coerceIn(0, 100)
                mainHandler.post { onProgress(p) }
            }
        )
    }

    private fun renderOneTextPng(
        tx: com.dorry.videoeditor.model.TextItem, w: Int, h: Int,
        textDir: File, k: Int, j: Int, textOverride: String? = null
    ): TextPng {
        val sizePx = (h * tx.sizePct / 100f).coerceAtLeast(12f)
        return TextRenderer.render(
            textOverride ?: tx.text, sizePx, tx.color,
            (w * 0.92f).toInt(),
            File(textDir, "text_${k}_$j.png")
        )
    }

    /**
     * Animasi Ketik: potong teks jadi prefix-prefix yang makin panjang
     * (maks 20 langkah, prefix terakhir = teks penuh). Prefix kosong
     * diganti 1 spasi supaya PNG-nya tetap valid.
     */
    private fun renderTypewriterPngs(
        tx: com.dorry.videoeditor.model.TextItem, w: Int, h: Int,
        textDir: File, k: Int
    ): List<TextPng> {
        val full = tx.text
        if (full.isBlank()) return listOf(renderOneTextPng(tx, w, h, textDir, k, 0))
        val steps = minOf(full.length, 20)
        return (1..steps).map { j ->
            val take = ((full.length * j + steps - 1) / steps).coerceIn(1, full.length)
            renderOneTextPng(tx, w, h, textDir, k, j, full.take(take))
        }
    }

    /**
     * Simpan hasil ke folder Download/DorryEditor lewat MediaStore
     * (tanpa izin penyimpanan eksternal di API 29+).
     */
    fun saveToDownloads(file: File): Uri? {
        return try {
            val name = "DorryEditor_${System.currentTimeMillis()}.mp4"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/DorryEditor"
                )
            }
            val uri = context.contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, values
            ) ?: return null
            context.contentResolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            }
            uri
        } catch (_: Exception) {
            null
        }
    }
}
