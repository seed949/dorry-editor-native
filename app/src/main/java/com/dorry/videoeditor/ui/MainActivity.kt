package com.dorry.videoeditor.ui

import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.fragment.app.Fragment
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ClippingMediaSource
import androidx.media3.exoplayer.source.ConcatenatingMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import android.view.SurfaceView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.arthenica.ffmpegkit.FFmpegKit
import com.dorry.videoeditor.DorryEditorApp
import com.dorry.videoeditor.R
import com.dorry.videoeditor.export.Exporter
import com.dorry.videoeditor.export.FilterGraph
import com.dorry.videoeditor.model.ClipType
import com.dorry.videoeditor.model.ProjectManager
import java.io.File

// ---------------------------------------------------------------------------
// MainActivity: pratinjau (Media3/ExoPlayer) + timeline + 5 tab.
// Pratinjau bersifat "kasar" seperti versi web: memutar klip video berurutan
// (trim + kecepatan diperhitungkan untuk posisi playhead), foto diputar
// lewat video proxy yang dibuat sekali di cache, efek/freeze/reverse dan
// filter warna TIDAK tampil di pratinjau — hanya di hasil export.
// Teks/subtitle tampil sebagai overlay saat waktunya aktif.
// ---------------------------------------------------------------------------

class MainActivity : AppCompatActivity() {

    lateinit var projectManager: ProjectManager
        private set
    lateinit var exporter: Exporter
        private set

    var selectedClipIndex: Int = 0

    private lateinit var player: ExoPlayer
    // Pratinjau memakai SurfaceView mentah + ExoPlayer (tanpa media3-ui):
    // PlayerView membawa WebViewSubtitleOutput (subclass android.webkit.WebView)
    // sehingga dex mengandung referensi WebView dan melanggar syarat "tanpa WebView".
    // Playback tetap dikendalikan kode aplikasi sendiri (play/pause/seek).
    private lateinit var surfaceView: SurfaceView
    private lateinit var subtitleView: TextView
    private lateinit var timelineRecycler: RecyclerView
    private lateinit var timelineAdapter: ClipAdapter

    private data class Seg(
        val clipIndex: Int,
        val startProject: Double,
        val durProject: Double,
        val speed: Double
    )

    private var segs: List<Seg> = emptyList()
    private val pollHandler = Handler(Looper.getMainLooper())
    private val pollRunnable = object : Runnable {
        override fun run() {
            updateSubtitle()
            pollHandler.postDelayed(this, 200)
        }
    }

    private val fragments: List<Fragment> by lazy {
        listOf(
            ClipFragment(), TextFragment(), OverlayFragment(),
            AudioFragment(), ExportFragment()
        )
    }
    private val tabButtons: List<Button> by lazy {
        listOf(
            findViewById(R.id.tab_clip),
            findViewById(R.id.tab_text),
            findViewById(R.id.tab_overlay),
            findViewById(R.id.tab_audio),
            findViewById(R.id.tab_export)
        )
    }
    private var currentTab = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val app = application as DorryEditorApp
        projectManager = app.projectManager
        exporter = app.exporter
        projectManager.load()

        surfaceView = findViewById(R.id.player_view)
        subtitleView = findViewById(R.id.subtitle_overlay)
        player = ExoPlayer.Builder(this).build()
        player.setVideoSurfaceView(surfaceView)

        timelineRecycler = findViewById(R.id.timeline_recycler)
        timelineRecycler.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rebuildTimelineAdapter()

        tabButtons.forEachIndexed { i, b -> b.setOnClickListener { switchTab(i) } }
        switchTab(0)
        refreshPreview()
        pollHandler.post(pollRunnable)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(0, 1, 0, "Proyek Baru")
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == 1) {
            AlertDialog.Builder(this)
                .setTitle("Proyek Baru")
                .setMessage("Buang proyek sekarang dan mulai dari kosong? Media yang sudah di-import tetap tersimpan di aplikasi.")
                .setPositiveButton("Ya, baru") { _, _ ->
                    projectManager.newProject()
                    selectedClipIndex = 0
                    onProjectChanged()
                    Toast.makeText(this, "Proyek baru dibuat", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Batal", null)
                .show()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onPause() {
        super.onPause()
        player.pause()
    }

    override fun onDestroy() {
        pollHandler.removeCallbacks(pollRunnable)
        player.release()
        super.onDestroy()
    }

    // ---- Kontrak untuk Fragment ----

    fun showToast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    /** Panggil setiap ada perubahan proyek: autosave + refresh timeline + preview. */
    fun onProjectChanged() {
        projectManager.autosave()
        rebuildTimelineAdapter()
        refreshPreview()
    }

    fun refreshPreview() {
        val keepTime = playheadSec()
        val project = projectManager.project
        val starts = FilterGraph.clipStartTimes(project)
        val factory = ProgressiveMediaSource.Factory(DefaultDataSource.Factory(this))
        val sources = mutableListOf<MediaSource>()
        val newSegs = mutableListOf<Seg>()
        var proxyNeeded = false

        project.clips.forEachIndexed { i, clip ->
            val eff = FilterGraph.clipEffDur(clip)
            val startProject = starts.getOrElse(i) { 0.0 }
            when (clip.type) {
                ClipType.VIDEO -> {
                    val file = projectManager.mediaFile(clip.fileName)
                    if (!file.exists()) return@forEachIndexed
                    val end = if (clip.end > 0) clip.end else clip.mediaDuration
                    val src = factory.createMediaSource(MediaItem.fromUri(Uri.fromFile(file)))
                    val clipped = ClippingMediaSource(
                        src,
                        (clip.start * 1_000_000).toLong(),
                        (end * 1_000_000).toLong()
                    )
                    sources.add(clipped)
                    newSegs.add(Seg(i, startProject, eff, clip.speed))
                }
                ClipType.IMAGE -> {
                    val proxy = proxyFile(clip.id)
                    if (proxy.exists()) {
                        sources.add(factory.createMediaSource(MediaItem.fromUri(Uri.fromFile(proxy))))
                        newSegs.add(Seg(i, startProject, eff, 1.0))
                    } else {
                        proxyNeeded = true
                    }
                }
            }
        }

        segs = newSegs
        if (sources.isEmpty()) {
            player.setMediaSource(ConcatenatingMediaSource())
            player.prepare()
            return
        }
        player.setMediaSource(ConcatenatingMediaSource(*sources.toTypedArray()))
        player.prepare()
        player.playWhenReady = false
        if (keepTime > 0.1) seekPreviewTo(keepTime)

        if (proxyNeeded) generateMissingProxies()
    }

    /** Posisi playhead dalam detik proyek (dipakai Split). */
    fun playheadSec(): Double {
        if (segs.isEmpty()) return 0.0
        val idx = player.currentMediaItemIndex
        if (idx < 0 || idx >= segs.size) return 0.0
        val seg = segs[idx]
        val t = seg.startProject + player.currentPosition / 1000.0 / seg.speed
        return t.coerceIn(0.0, FilterGraph.totalDuration(projectManager.project))
    }

    fun seekPreviewTo(sec: Double) {
        if (segs.isEmpty()) return
        val total = FilterGraph.totalDuration(projectManager.project)
        val t = sec.coerceIn(0.0, maxOf(0.0, total - 0.05))
        val idx = segs.indexOfFirst { t >= it.startProject && t < it.startProject + it.durProject }
            .takeIf { it >= 0 } ?: (segs.size - 1)
        val seg = segs[idx]
        val posMs = ((t - seg.startProject) * seg.speed * 1000).toLong().coerceAtLeast(0L)
        player.seekTo(idx, posMs)
    }

    fun playPreview() {
        player.play()
    }

    fun pausePreview() {
        player.pause()
    }

    /** Putar file hasil export di pratinjau. */
    fun playExportedFile() {
        val file = exporter.outputFile
        if (!file.exists()) {
            showToast("Belum ada hasil export")
            return
        }
        val factory = ProgressiveMediaSource.Factory(DefaultDataSource.Factory(this))
        player.setMediaSource(factory.createMediaSource(MediaItem.fromUri(Uri.fromFile(file))))
        player.prepare()
        player.play()
        switchTab(0)
    }

    // ---- Internal ----

    private fun rebuildTimelineAdapter() {
        timelineAdapter = ClipAdapter(
            projectManager.project.clips,
            onSelect = { i ->
                selectedClipIndex = i
                rebuildTimelineAdapter()
                val starts = FilterGraph.clipStartTimes(projectManager.project)
                seekPreviewTo(starts.getOrElse(i) { 0.0 })
            },
            selectedIndex = selectedClipIndex
        )
        timelineRecycler.adapter = timelineAdapter
    }

    private fun switchTab(index: Int) {
        currentTab = index
        tabButtons.forEachIndexed { i, b ->
            b.setBackgroundColor(if (i == index) Color.parseColor("#BDBDBD") else Color.TRANSPARENT)
        }
        val fm = supportFragmentManager
        val tx = fm.beginTransaction()
        fragments.forEachIndexed { i, f ->
            if (f.isAdded) tx.hide(f)
        }
        val frag = fragments[index]
        if (frag.isAdded) tx.show(frag) else tx.add(R.id.fragment_container, frag)
        tx.commitAllowingStateLoss()
    }

    private fun updateSubtitle() {
        val t = playheadSec()
        val active = projectManager.project.texts.filter { t >= it.start && t <= it.end }
        if (active.isEmpty() || !player.isPlaying) {
            subtitleView.visibility = TextView.GONE
            return
        }
        val tx = active.first()
        subtitleView.text = tx.text
        subtitleView.visibility = TextView.VISIBLE
        val lp = subtitleView.layoutParams as FrameLayout.LayoutParams
        lp.gravity = when (tx.pos) {
            com.dorry.videoeditor.model.TextPos.TOP -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
            com.dorry.videoeditor.model.TextPos.CENTER -> Gravity.CENTER
            else -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }
        lp.bottomMargin = if (tx.pos == com.dorry.videoeditor.model.TextPos.BOTTOM) 120 else 24
        lp.topMargin = if (tx.pos == com.dorry.videoeditor.model.TextPos.TOP) 24 else 0
        subtitleView.layoutParams = lp
        val baseSp = 18f
        subtitleView.textSize = baseSp * (tx.sizePct / 5f).coerceIn(0.6f, 2.4f)
    }

    private fun proxyFile(clipId: String): File =
        File(cacheDir, "proxy_$clipId.mp4")

    /** Buat video proxy sekali untuk klip foto (supaya bisa diputar di preview). */
    private fun generateMissingProxies() {
        val project = projectManager.project
        project.clips.filter { it.type == ClipType.IMAGE }.forEach { clip ->
            val proxy = proxyFile(clip.id)
            if (proxy.exists()) return@forEach
            val img = projectManager.mediaFile(clip.fileName)
            if (!img.exists()) return@forEach
            val eff = FilterGraph.clipEffDur(clip)
            val args = arrayOf(
                "-loop", "1", "-t", String.format("%.2f", eff),
                "-i", img.absolutePath,
                "-c:v", "libx264", "-preset", "veryfast", "-crf", "20",
                "-pix_fmt", "yuv420p", "-an", "-y", proxy.absolutePath
            )
            FFmpegKit.executeWithArgumentsAsync(args) { s ->
                val ok = com.arthenica.ffmpegkit.ReturnCode.isSuccess(s.returnCode)
                if (ok) runOnUiThread { refreshPreview() }
            }
        }
    }
}
