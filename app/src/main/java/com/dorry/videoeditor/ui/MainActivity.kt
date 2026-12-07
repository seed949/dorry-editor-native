package com.dorry.videoeditor.ui

import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.media3.common.C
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
import java.util.Locale

// ---------------------------------------------------------------------------
// MainActivity: pratinjau (Media3/ExoPlayer) + timeline 2 track + toolbar
// 10 alat gaya CapCut + panel alat bawah.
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
    private lateinit var previewFrame: AspectRatioFrameLayout
    private lateinit var subtitleView: TextView
    private lateinit var rulerView: TimeRulerView
    private lateinit var timelineRecycler: RecyclerView
    private lateinit var timelineAdapter: ClipAdapter
    private lateinit var timelineAudioRecycler: RecyclerView
    private lateinit var audioTrackAdapter: AudioTrackAdapter

    private lateinit var bottomPanel: LinearLayout
    private lateinit var tvPanelTitle: TextView
    private lateinit var btnPlayPause: ImageButton
    private lateinit var tvTimeLabel: TextView
    private lateinit var playhead: View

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
            updatePlaybackUi()
            pollHandler.postDelayed(this, 200)
        }
    }

    // Urutan fragment = urutan toolbar (10 alat) + Export di akhir.
    private val fragments: List<Fragment> by lazy {
        listOf(
            ClipFragment(), SpeedFragment(), TextFragment(), AudioFragment(),
            FilterFragment(), EffectsFragment(), StickerFragment(), OverlayFragment(),
            RatioFragment(), BackgroundFragment(), ExportFragment()
        )
    }
    private val panelTitles: List<String> by lazy {
        listOf(
            getString(R.string.tool_cut), getString(R.string.tool_speed),
            getString(R.string.tool_text), getString(R.string.tool_audio),
            getString(R.string.tool_filter), getString(R.string.tool_effects),
            getString(R.string.tool_sticker), getString(R.string.tool_overlay),
            getString(R.string.tool_ratio), getString(R.string.tool_background),
            getString(R.string.export)
        )
    }
    // Item toolbar kini ikon+label (LinearLayout vertikal), bukan Button.
    private val toolButtons: List<View> by lazy {
        listOf(
            findViewById(R.id.tool_cut),
            findViewById(R.id.tool_speed),
            findViewById(R.id.tool_text),
            findViewById(R.id.tool_audio),
            findViewById(R.id.tool_filter),
            findViewById(R.id.tool_effects),
            findViewById(R.id.tool_sticker),
            findViewById(R.id.tool_overlay),
            findViewById(R.id.tool_ratio),
            findViewById(R.id.tool_background)
        )
    }
    // Indeks alat yang sedang tampil di panel; -1 = panel tersembunyi.
    // Indeks 10 (Export) bukan alat toolbar, jadi tidak ada highlight.
    private var currentTool = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge-to-edge (wajib targetSdk 35): konten TIDAK boleh menabrak
        // status bar / navigation bar. Terapkan inset sistem sebagai padding
        // root — header jatuh di bawah jam/baterai, toolbar & panel di atas
        // nav bar. Tanpa ini (v1.1.0) judul menabrak jam 05:42 dan tombol
        // HAPUS KLIP tertutup nav bar.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)
        val root = findViewById<View>(R.id.root_layout)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val sys = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(0, sys.top, 0, sys.bottom)
            insets
        }

        val app = application as DorryEditorApp
        projectManager = app.projectManager
        exporter = app.exporter
        projectManager.load()

        surfaceView = findViewById(R.id.player_view)
        previewFrame = findViewById(R.id.preview_frame)
        subtitleView = findViewById(R.id.subtitle_overlay)
        player = ExoPlayer.Builder(this).build()
        // Fit-center, jangan pernah stretch: video menjaga aspeknya, sisa
        // ruang jadi black bar (letterbox) di dalam frame 9:16.
        player.setVideoScalingMode(C.VIDEO_SCALING_MODE_SCALE_TO_FIT)
        player.setVideoSurfaceView(surfaceView)

        bottomPanel = findViewById(R.id.bottom_panel)
        tvPanelTitle = findViewById(R.id.tv_panel_title)
        btnPlayPause = findViewById(R.id.btn_play_pause)
        tvTimeLabel = findViewById(R.id.tv_time_label)
        playhead = findViewById(R.id.playhead)
        rulerView = findViewById(R.id.time_ruler)
        // Scrub ala CapCut: sentuh/geser ruler waktu untuk pindah playhead.
        rulerView.onSeek = { sec -> seekPreviewTo(sec) }

        timelineRecycler = findViewById(R.id.timeline_recycler)
        timelineRecycler.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        timelineAudioRecycler = findViewById(R.id.timeline_audio_recycler)
        timelineAudioRecycler.layoutManager =
            LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false)
        rebuildTimelineAdapter()
        rebuildAudioTrackAdapter()

        toolButtons.forEachIndexed { i, b -> b.setOnClickListener { showPanel(i) } }
        findViewById<Button>(R.id.btn_panel_close).setOnClickListener { hidePanel() }
        findViewById<Button>(R.id.btn_export).setOnClickListener { showPanel(10) }
        findViewById<Button>(R.id.btn_new_project).setOnClickListener { confirmNewProject() }
        // X di header (ala CapCut): tutup panel dulu, kalau tidak ada panel
        // yang terbuka, keluar dari editor.
        findViewById<ImageButton>(R.id.btn_close_editor).setOnClickListener {
            if (bottomPanel.visibility == View.VISIBLE) hidePanel() else finish()
        }
        // Mini-toolbar vertikal + baris "+ Tambahkan ..." di timeline.
        findViewById<View>(R.id.mini_audio).setOnClickListener { showPanel(3) }
        findViewById<View>(R.id.mini_text).setOnClickListener { showPanel(2) }
        findViewById<View>(R.id.row_add_audio).setOnClickListener { showPanel(3) }
        findViewById<View>(R.id.row_add_text).setOnClickListener { showPanel(2) }

        btnPlayPause.setOnClickListener {
            if (player.isPlaying) player.pause() else player.play()
            updatePlaybackUi()
        }

        refreshPreview()
        pollHandler.post(pollRunnable)
    }

    private fun confirmNewProject() {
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

    /** Tampilkan panel alat + fragment-nya; ketuk alat yang sama lagi = tutup. */
    fun showPanel(index: Int) {
        if (index == currentTool && bottomPanel.visibility == View.VISIBLE) {
            hidePanel()
            return
        }
        currentTool = index
        tvPanelTitle.text = panelTitles.getOrElse(index) { "" }
        bottomPanel.visibility = View.VISIBLE
        highlightTool()
        val fm = supportFragmentManager
        val tx = fm.beginTransaction()
        fragments.forEachIndexed { _, f ->
            if (f.isAdded) tx.hide(f)
        }
        val frag = fragments[index]
        if (frag.isAdded) tx.show(frag) else tx.add(R.id.fragment_container, frag)
        tx.commitAllowingStateLoss()
    }

    /** Sembunyikan panel alat. */
    fun hidePanel() {
        currentTool = -1
        bottomPanel.visibility = View.GONE
        highlightTool()
        val fm = supportFragmentManager
        val tx = fm.beginTransaction()
        fragments.forEachIndexed { _, f ->
            if (f.isAdded) tx.hide(f)
        }
        tx.commitAllowingStateLoss()
    }

    private fun highlightTool() {
        val accent = getColor(R.color.accent)
        val muted = getColor(R.color.muted)
        toolButtons.forEachIndexed { i, b ->
            val active = i == currentTool
            // Item toolbar = LinearLayout vertikal: anak 0 = ikon, anak 1 = label.
            val vg = b as ViewGroup
            (vg.getChildAt(0) as ImageView).setColorFilter(if (active) accent else muted)
            (vg.getChildAt(1) as TextView).setTextColor(if (active) accent else muted)
            if (active) b.setBackgroundResource(R.drawable.bg_tool_active)
            else b.setBackgroundColor(Color.TRANSPARENT)
        }
    }

    /** Panggil setiap ada perubahan proyek: autosave + refresh timeline + preview. */
    fun onProjectChanged() {
        projectManager.autosave()
        rebuildTimelineAdapter()
        rebuildAudioTrackAdapter()
        refreshPreview()
    }

    fun refreshPreview() {
        applyPreviewRatio()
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

    /** Samakan frame preview dengan rasio proyek (default 9:16). Dipanggil
     *  tiap refreshPreview, jadi ganti rasio di panel Rasio langsung
     *  mengubah frame preview (16:9 jadi kotak lebar, dst.). */
    private fun applyPreviewRatio() {
        if (::previewFrame.isInitialized) {
            previewFrame.setAspectRatioString(projectManager.project.ratio)
        }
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
        hidePanel()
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

    private fun rebuildAudioTrackAdapter() {
        audioTrackAdapter = AudioTrackAdapter(projectManager.project.music)
        timelineAudioRecycler.adapter = audioTrackAdapter
    }

    /** Ikon play/pause + label waktu + ruler + posisi playhead, tiap tick poll. */
    private fun updatePlaybackUi() {
        if (!::btnPlayPause.isInitialized) return
        btnPlayPause.setImageResource(
            if (player.isPlaying) android.R.drawable.ic_media_pause
            else android.R.drawable.ic_media_play
        )
        val total = FilterGraph.totalDuration(projectManager.project)
        val cur = playheadSec()
        tvTimeLabel.text = "${fmtTime(cur)} / ${fmtTime(total)}"
        if (::rulerView.isInitialized) {
            rulerView.setTotalDuration(total)
            rulerView.setScrollOffset(timelineRecycler.computeHorizontalScrollOffset())
        }
        // Playhead: x = fraksi waktu * lebar konten - offset scroll, dijepit
        // ke lebar RecyclerView. Playhead kini anak FrameLayout kolom track
        // (bukan root timeline), jadi tanpa offset kolom kiri.
        val width = timelineRecycler.width
        if (width > 0 && total > 0) {
            val range = timelineRecycler.computeHorizontalScrollRange().toDouble()
            val offset = timelineRecycler.computeHorizontalScrollOffset().toDouble()
            val x = (cur / total * range - offset).coerceIn(0.0, (width - 2).toDouble())
            playhead.translationX = x.toFloat()
        }
    }

    private fun fmtTime(sec: Double): String {
        val s = sec.coerceAtLeast(0.0).toInt()
        return "${s / 60}:${String.format(Locale.US, "%02d", s % 60)}"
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
        lp.bottomMargin = 24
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
