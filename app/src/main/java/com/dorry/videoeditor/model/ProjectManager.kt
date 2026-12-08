package com.dorry.videoeditor.model

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import com.arthenica.ffmpegkit.FFprobeKit
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

// ---------------------------------------------------------------------------
// Menyimpan proyek + media di penyimpanan privat aplikasi (filesDir).
// - project.json: struktur proyek (autosave, debounce 800 ms)
// - media/: salinan semua media import (video/foto/audio/voiceover)
//   supaya proyek pulih utuh setelah aplikasi ditutup (seperti IndexedDB
//   di versi web). Tidak butuh izin penyimpanan eksternal untuk ini.
// ---------------------------------------------------------------------------

class ProjectManager(private val context: Context) {

    var project: Project = Project()
        private set

    private val handler = Handler(Looper.getMainLooper())
    private var savePending = false

    val mediaDir: File get() = File(context.filesDir, "media").apply { mkdirs() }
    private val projectFile: File get() = File(context.filesDir, "project.json")

    fun mediaFile(fileName: String): File = File(mediaDir, fileName)

    /** Muat proyek tersimpan (kalau ada). Kembalikan true bila ada proyek lama. */
    fun load(): Boolean {
        return try {
            if (!projectFile.exists()) return false
            project = Project.fromJson(projectFile.readText())
            // Bersihkan referensi media yang filenya hilang (mis. dihapus manual).
            project.clips.removeAll { it.fileName.isNotEmpty() && !mediaFile(it.fileName).exists() }
            project.overlays.removeAll { it.fileName.isNotEmpty() && !mediaFile(it.fileName).exists() }
            project.music.removeAll { it.fileName.isNotEmpty() && !mediaFile(it.fileName).exists() }
            true
        } catch (e: Exception) {
            project = Project()
            false
        }
    }

    fun saveNow() {
        try {
            projectFile.writeText(project.toJson().toString())
        } catch (_: Exception) {
        }
    }

    /** Autosave dengan debounce — dipanggil setiap ada perubahan proyek. */
    fun autosave() {
        if (savePending) return
        savePending = true
        handler.postDelayed({
            savePending = false
            saveNow()
        }, 800)
    }

    fun newProject() {
        project = Project()
        saveNow()
    }

    /** Ganti seluruh proyek (dipakai Template v1.3.0) + simpan langsung. */
    fun replaceProject(p: Project) {
        project = p
        saveNow()
    }

    /**
     * Salin media dari URI (galeri/SAF) ke mediaDir. Kembalikan nama file baru.
     * @param ext ekstensi yang dipakai kalau nama asli tidak punya ekstensi
     */
    fun importMedia(uri: Uri, ext: String): String? {
        return try {
            val resolver: ContentResolver = context.contentResolver
            val name = "m_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.$ext"
            val out = mediaFile(name)
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(out).use { output -> input.copyTo(output) }
            } ?: return null
            name
        } catch (_: Exception) {
            null
        }
    }

    /** Salin file biasa (mis. hasil rekaman) ke mediaDir. */
    fun importFile(src: File, ext: String): String? {
        return try {
            val name = "m_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.$ext"
            val out = mediaFile(name)
            FileInputStream(src).use { input ->
                FileOutputStream(out).use { output -> input.copyTo(output) }
            }
            src.delete()
            name
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Probe durasi + ada/tidaknya trek audio memakai FFprobeKit.
     * Jalan di thread latar; hasil lewat callback di thread utama.
     */
    fun probeMedia(fileName: String, onDone: (durationSec: Double, hasAudio: Boolean) -> Unit) {
        Thread {
            var dur = 0.0
            var audio = false
            try {
                val session = FFprobeKit.getMediaInformation(mediaFile(fileName).absolutePath)
                val info = session.mediaInformation
                dur = info?.duration?.toDoubleOrNull() ?: 0.0
                audio = info?.streams?.any { it.type == "audio" } == true
            } catch (_: Exception) {
            }
            val d = dur; val a = audio
            handler.post { onDone(d, a) }
        }.start()
    }

    /** Hapus file media yang tidak dipakai proyek mana pun. */
    fun pruneUnusedMedia() {
        try {
            val used = mutableSetOf<String>()
            project.clips.forEach { used.add(it.fileName) }
            project.overlays.forEach { used.add(it.fileName) }
            project.music.forEach { used.add(it.fileName) }
            mediaDir.listFiles()?.forEach { if (it.name !in used) it.delete() }
        } catch (_: Exception) {
        }
    }
}
