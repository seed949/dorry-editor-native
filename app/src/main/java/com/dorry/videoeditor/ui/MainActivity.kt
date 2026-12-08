package com.dorry.videoeditor.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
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
import com.dorry.videoeditor.model.OverlayItem
import com.dorry.videoeditor.model.ProjectManager
import com.dorry.videoeditor.model.Templates
import com.dorry.videoeditor.model.TextAnim
import com.dorry.videoeditor.model.Transition
import java.io.File
import java.util.Locale
import java.util.UUID

// ---------------------------------------------------------------------------
// MainActivity: pratinjau (Media3/ExoPlayer) + timeline 2 track + toolbar
// 11 alat gaya CapCut + panel alat bawah.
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

    var selectedClipIndex: Int = -1

    // Toolbar kontekstual ala CapCut (v1.2.0): toolbar utama vs toolbar klip.
    private lateinit var toolbarMain: View
    private lateinit var toolbarClip: View

    // Pratinjau overlay (PiP) + drag teks/overlay di preview (v1.2.0).
    private lateinit var overlayPreview: ImageView
    private var draggingText = false
    private var draggingOverlay = false
    private val overlayBitmapCache = HashMap<String, Bitmap?>()
    private var activeOverlayItem: OverlayItem? = null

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
            updateOverlayPreview()
            updatePlaybackUi()
            pollHandler.postDelayed(this, 200)
        }
    }

    // Urutan fragment = urutan toolbar (11 alat) + Export di akhir.
    private val fragments: List<Fragment> by lazy {
        listOf(
            ClipFragment(), SpeedFragment(), TextFragment(), AudioFragment(),
            FilterFragment(), EffectsFragment(), StickerFragment(), OverlayFragment(),
            RatioFragment(), BackgroundFragment(), TemplateFragment(), ExportFragment()
        )
    }
    private val panelTitles: List<String> by lazy {
        listOf(
            getString(R.string.tool_cut), getString(R.string.tool_speed),
            getString(R.string.tool_text), getString(R.string.tool_audio),
            getString(R.string.tool_filter), getString(R.string.tool_effects),
            getString(R.string.tool_sticker), getString(R.string.tool_overlay),
            getString(R.string.tool_ratio), getString(R.string.tool_background),
            getString(R.string.tool_template),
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
            findViewById(R.id.tool_background),
            findViewById(R.id.tool_template)
        )
    }
    // Indeks alat yang sedang tampil di panel; -1 = panel tersembunyi.
    // Indeks 11 (Export) bukan alat toolbar, jadi tidak ada highlight.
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
        overlayPreview = findViewById(R.id.overlay_preview)
        toolbarMain = findViewById(R.id.toolbar_main)
        toolbarClip = findViewById(R.id.toolbar_clip)
        // Drag teks/overlay langsung di preview (v1.2.0, ala CapCut).
        subtitleView.setOnTouchListener { v, e -> onDragText(v, e) }
        overlayPreview.setOnTouchListener { v, e -> onDragOverlay(v, e) }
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
        // Toolbar klip kontekstual (v1.2.0): hanya tampil kalau ada klip dipilih.
        findViewById<View>(R.id.tool_clip_cut).setOnClickListener { showPanel(0) }
        findViewById<View>(R.id.tool_clip_split).setOnClickListener { splitSelectedClipAtPlayhead() }
        findViewById<View>(R.id.tool_clip_speed).setOnClickListener { showPanel(1) }
        findViewById<View>(R.id.tool_clip_delete).setOnClickListener { deleteSelectedClip() }
        findViewById<Button>(R.id.btn_panel_close).setOnClickListener { hidePanel() }
        findViewById<Button>(R.id.btn_export).setOnClickListener { showPanel(11) }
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
        updateToolbarMode()
        pollHandler.post(pollRunnable)
    }

    private fun confirmNewProject() {
        AlertDialog.Builder(this)
            .setTitle("Proyek Baru")
            .setMessage("Buang proyek sekarang dan mulai dari kosong? Media yang sudah di-import tetap tersimpan di aplikasi.")
            .setPositiveButton("Ya, baru") { _, _ ->
                projectManager.newProject()
                selectedClipIndex = -1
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
        if (selectedClipIndex >= projectManager.project.clips.size) {
            selectedClipIndex = projectManager.project.clips.size - 1
        }
        projectManager.autosave()
        updateToolbarMode()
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
                // Ketuk klip yang sudah dipilih = batal pilih (toolbar kembali
                // ke menu utama). Ketuk klip lain = pilih klip itu.
                selectedClipIndex = if (i == selectedClipIndex) -1 else i
                updateToolbarMode()
                rebuildTimelineAdapter()
                if (selectedClipIndex >= 0) {
                    val starts = FilterGraph.clipStartTimes(projectManager.project)
                    seekPreviewTo(starts.getOrElse(i) { 0.0 })
                }
            },
            selectedIndex = selectedClipIndex,
            onTransitionClick = { junction -> showTransitionPicker(junction) }
        )
        timelineRecycler.adapter = timelineAdapter
        // Ketuk area kosong timeline = batal pilih klip.
        timelineRecycler.setOnClickListener {
            if (selectedClipIndex >= 0) {
                selectedClipIndex = -1
                updateToolbarMode()
                rebuildTimelineAdapter()
            }
        }
    }

    /** Toolbar kontekstual ala CapCut: ada klip dipilih → alat klip saja;
     *  tidak ada → menu utama (11 alat). */
    fun updateToolbarMode() {
        val clips = projectManager.project.clips
        if (selectedClipIndex !in clips.indices) selectedClipIndex = -1
        val clipSelected = selectedClipIndex >= 0
        toolbarMain.visibility = if (clipSelected) View.GONE else View.VISIBLE
        toolbarClip.visibility = if (clipSelected) View.VISIBLE else View.GONE
    }

    /** Bagi klip terpilih di posisi playhead (dipakai toolbar klip +
     *  tombol Split di panel Potong). Logika dipindah dari ClipFragment
     *  supaya satu sumber kebenaran. */
    fun splitSelectedClipAtPlayhead() {
        val project = projectManager.project
        val idx = selectedClipIndex
        if (idx !in project.clips.indices) {
            showToast(getString(R.string.toast_select_clip_first))
            return
        }
        val clip = project.clips[idx]
        if (clip.type == ClipType.IMAGE) {
            showToast(getString(R.string.toast_image_no_split))
            return
        }
        if (clip.freeze) {
            showToast(getString(R.string.toast_freeze_no_split))
            return
        }
        val starts = FilterGraph.clipStartTimes(project)
        val playhead = playheadSec()
        val start = starts[idx]
        val eff = FilterGraph.clipEffDur(clip)
        val offset = playhead - start
        if (offset <= 0.1 || offset >= eff - 0.1) {
            showToast(getString(R.string.toast_no_clip_split))
            return
        }
        val effEnd = if (clip.end > 0) clip.end else clip.mediaDuration
        val cutPoint = clip.start + offset * clip.speed
        val first = clip.copy(end = cutPoint)
        val second = clip.copy(
            id = UUID.randomUUID().toString(),
            start = cutPoint, end = effEnd
        )
        project.clips[idx] = first
        project.clips.add(idx + 1, second)
        selectedClipIndex = idx + 1
        onProjectChanged()
    }

    /** Hapus klip terpilih (dipakai toolbar klip + panel Potong). */
    fun deleteSelectedClip() {
        val clips = projectManager.project.clips
        val idx = selectedClipIndex
        if (idx !in clips.indices) {
            showToast(getString(R.string.toast_select_clip_first))
            return
        }
        clips.removeAt(idx)
        if (selectedClipIndex >= clips.size) selectedClipIndex = clips.size - 1
        onProjectChanged()
        showToast(getString(R.string.clip_deleted))
    }

    /** Terapkan template (v1.3.0): ganti proyek sekarang dengan timeline
     *  template (slot kosong + teks placeholder), lalu refresh semua. */
    fun applyTemplate(kind: String) {
        val project = when (kind) {
            Templates.DRAMA_60 -> Templates.drama60()
            Templates.JEDAG_JEDUG -> Templates.jedagJedug()
            else -> return
        }
        projectManager.replaceProject(project)
        selectedClipIndex = -1
        onProjectChanged()
        showToast(getString(R.string.template_applied))
    }

    /** Speed ramp v1.3.0: bagi klip terpilih jadi segmen-segmen dengan
     *  kecepatan bertahap (memakai setpts/atempo yang sudah ada — tiap
     *  segmen jadi klip sendiri di timeline, mewarisi nama klip asli).
     *  Segmen terakhir menyimpan transisi asli ke klip berikut;
     *  sambungan antar segmen selalu Potong. */
    fun applySpeedRamp(speeds: List<Double>) {
        val project = projectManager.project
        val idx = selectedClipIndex
        if (idx !in project.clips.indices) {
            showToast(getString(R.string.toast_select_clip_first))
            return
        }
        val clip = project.clips[idx]
        if (clip.freeze) {
            showToast(getString(R.string.toast_freeze_no_split))
            return
        }
        val n = speeds.size
        if (n < 2) return
        val parts = mutableListOf<com.dorry.videoeditor.model.Clip>()
        when (clip.type) {
            ClipType.VIDEO -> {
                val rawEnd = if (clip.end > 0) clip.end else clip.mediaDuration
                if (rawEnd - clip.start < 0.2) {
                    showToast(getString(R.string.toast_no_clip_split))
                    return
                }
                val step = (rawEnd - clip.start) / n
                for (k in 0 until n) {
                    parts.add(
                        clip.copy(
                            id = UUID.randomUUID().toString(),
                            start = clip.start + k * step,
                            end = clip.start + (k + 1) * step,
                            speed = speeds[k],
                            transition = if (k == n - 1) clip.transition else Transition.CUT
                        )
                    )
                }
            }
            ClipType.IMAGE -> {
                if (clip.duration < 0.2) {
                    showToast(getString(R.string.toast_no_clip_split))
                    return
                }
                val step = clip.duration / n
                for (k in 0 until n) {
                    parts.add(
                        clip.copy(
                            id = UUID.randomUUID().toString(),
                            duration = step,
                            speed = speeds[k],
                            transition = if (k == n - 1) clip.transition else Transition.CUT
                        )
                    )
                }
            }
        }
        project.clips.removeAt(idx)
        project.clips.addAll(idx, parts)
        selectedClipIndex = idx
        onProjectChanged()
        showToast(getString(R.string.speed_ramp_applied))
    }

    /** Pilih transisi untuk sambungan setelah klip [junction] (kotak putih
     *  di antara dua klip di timeline). Satu ketuk, langsung tersimpan. */
    private fun showTransitionPicker(junction: Int) {
        val clips = projectManager.project.clips
        if (junction !in clips.indices || junction >= clips.size - 1) return
        val clip = clips[junction]
        val names = arrayOf(
            getString(R.string.transition_cut),
            getString(R.string.transition_fade),
            getString(R.string.transition_dissolve),
            getString(R.string.transition_wipe)
        )
        val values = arrayOf(
            Transition.CUT, Transition.FADE, Transition.DISSOLVE, Transition.WIPE
        )
        val checked = values.indexOf(clip.transition).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.transition_title)
            .setSingleChoiceItems(names, checked) { dialog, which ->
                clip.transition = values[which]
                projectManager.autosave()
                rebuildTimelineAdapter()
                refreshPreview()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun rebuildAudioTrackAdapter() {
        audioTrackAdapter = AudioTrackAdapter(
            projectManager.project.music, projectManager.mediaDir
        )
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

    /** Subtitle aktif di waktu playhead. Kalau keyframe teks aktif, posisi
     *  mengikuti keyframe (x0/y0 dalam % canvas) — ini yang dipakai drag
     *  teks di preview. Kalau tidak, posisi mengikuti pilihan Bawah/Tengah/
     *  Atas seperti dulu. Tampil juga saat dijeda (keadaan frame sekarang),
     *  bukan hanya saat memutar. Saat teks sedang di-drag, jangan
     *  timpa posisinya dari sini. */
    private fun updateSubtitle() {
        if (draggingText) return
        val t = playheadSec()
        val active = projectManager.project.texts.filter { t >= it.start && t <= it.end }
        if (active.isEmpty()) {
            subtitleView.visibility = TextView.GONE
            return
        }
        val tx = active.first()
        subtitleView.text = tx.text
        subtitleView.visibility = TextView.VISIBLE
        val lp = subtitleView.layoutParams as FrameLayout.LayoutParams
        val kf = tx.keyframes
        if (kf.enabled) {
            // Posisi bebas hasil drag: kiri-atas teks = (x0%, y0%) canvas.
            val fw = previewFrame.width.coerceAtLeast(1)
            val fh = previewFrame.height.coerceAtLeast(1)
            lp.gravity = Gravity.TOP or Gravity.START
            lp.leftMargin = (kf.x0 / 100f * fw).toInt()
            lp.topMargin = (kf.y0 / 100f * fh).toInt()
            lp.bottomMargin = 0
        } else {
            lp.gravity = when (tx.pos) {
                com.dorry.videoeditor.model.TextPos.TOP -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
                com.dorry.videoeditor.model.TextPos.CENTER -> Gravity.CENTER
                else -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            }
            lp.leftMargin = 0
            lp.bottomMargin = 24
            lp.topMargin = if (tx.pos == com.dorry.videoeditor.model.TextPos.TOP) 24 else 0
        }
        subtitleView.layoutParams = lp
        val baseSp = 18f
        subtitleView.textSize = baseSp * (tx.sizePct / 5f).coerceIn(0.6f, 2.4f)
        // Pratinjau animasi teks preset v1.3.0 (hasil export memakai
        // FilterGraph yang sama polanya): Fade = alpha naik/turun,
        // Geser = naik dari bawah, Pop = membesar, Ketik = huruf muncul
        // bertahap. Reset dulu supaya teks tanpa animasi tidak mewarisi
        // transform teks sebelumnya.
        val dur = (tx.end - tx.start).coerceAtLeast(0.1)
        val rel = (t - tx.start).coerceIn(0.0, dur)
        subtitleView.alpha = 1f
        subtitleView.translationY = 0f
        subtitleView.scaleX = 1f
        subtitleView.scaleY = 1f
        when (tx.anim) {
            TextAnim.FADE -> {
                val fd = minOf(0.5, dur / 2.0).coerceAtLeast(0.05)
                val a = minOf(rel / fd, (dur - rel) / fd, 1.0).coerceIn(0.0, 1.0)
                subtitleView.alpha = a.toFloat()
            }
            TextAnim.SLIDE_UP -> {
                val p = (rel / 0.5).coerceIn(0.0, 1.0)
                subtitleView.translationY = ((1.0 - p) * 60.0).toFloat()
            }
            TextAnim.POP -> {
                val p = (rel / 0.4).coerceIn(0.0, 1.0)
                val s = (0.5 + 0.5 * p).toFloat()
                subtitleView.scaleX = s
                subtitleView.scaleY = s
            }
            TextAnim.TYPEWRITER -> {
                val n = tx.text.length
                if (n > 0) {
                    val shown = ((n * rel / dur).toInt()).coerceIn(0, n)
                    subtitleView.text = tx.text.take(maxOf(1, shown))
                }
            }
            else -> {}
        }
    }

    /** Overlay aktif di waktu playhead, ditampilkan di atas preview (dulu
     *  overlay tidak tampil sama sekali di preview). Posisi mengikuti
     *  x/y/w % item (atau keyframe kalau aktif) — sama seperti export.
     *  Saat overlay sedang di-drag, jangan timpa posisinya dari sini. */
    private fun updateOverlayPreview() {
        if (draggingOverlay) return
        val t = playheadSec()
        val active = projectManager.project.overlays.firstOrNull { t >= it.start && t <= it.end }
        if (active == null) {
            overlayPreview.visibility = View.GONE
            activeOverlayItem = null
            return
        }
        val fw = previewFrame.width
        val fh = previewFrame.height
        if (fw <= 0 || fh <= 0) return
        activeOverlayItem = active
        val bmp = overlayBitmapFor(active)
        if (bmp == null) {
            overlayPreview.visibility = View.GONE
            return
        }
        val kf = active.keyframes
        val xPct = if (kf.enabled) kf.x0 else active.x
        val yPct = if (kf.enabled) kf.y0 else active.y
        val wPx = (active.w / 100f * fw).toInt().coerceAtLeast(1)
        val hPx = (wPx.toFloat() * bmp.height / bmp.width).toInt().coerceAtLeast(1)
        overlayPreview.setImageBitmap(bmp)
        val lp = overlayPreview.layoutParams as FrameLayout.LayoutParams
        lp.width = wPx
        lp.height = hPx
        lp.gravity = Gravity.TOP or Gravity.START
        lp.leftMargin = (xPct / 100f * fw).toInt().coerceIn(0, maxOf(0, fw - wPx))
        lp.topMargin = (yPct / 100f * fh).toInt().coerceIn(0, maxOf(0, fh - hPx))
        lp.bottomMargin = 0
        overlayPreview.layoutParams = lp
        overlayPreview.visibility = View.VISIBLE
    }

    /** Bitmap pratinjau overlay: gambar langsung, video = frame tengah
     *  rentangnya. Di-cache per file supaya poll 200ms tidak decode ulang. */
    private fun overlayBitmapFor(ov: OverlayItem): Bitmap? {
        val cached = overlayBitmapCache[ov.fileName]
        if (cached != null) return cached
        val file = projectManager.mediaFile(ov.fileName)
        if (!file.exists()) return null
        val bmp: Bitmap? = try {
            if (ov.type == ClipType.IMAGE) {
                BitmapFactory.decodeFile(file.absolutePath)
            } else {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(file.absolutePath)
                    val mid = ((ov.start + ov.end) / 2 * 1_000_000).toLong()
                    retriever.getFrameAtTime(mid, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } finally {
                    try { retriever.release() } catch (_: Exception) {}
                }
            }
        } catch (_: Exception) {
            null
        }
        // Perkecil supaya pratinjau ringan (lebar maks 720px).
        val scaled = if (bmp != null && bmp.width > 720) {
            val h = (720f * bmp.height / bmp.width).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(bmp, 720, h, true).also { bmp.recycle() }
        } else {
            bmp
        }
        overlayBitmapCache[ov.fileName] = scaled
        return scaled
    }

    // ---- Drag teks / overlay langsung di preview (ala CapCut) ----

    private var dragStartX = 0f
    private var dragStartY = 0f
    private var dragViewLeft = 0
    private var dragViewTop = 0
    private var dragMoved = false

    /** Geser subtitle di preview dengan jari. Posisi akhir disimpan ke
     *  keyframe teks (x0=x1, y0=y1 dalam % canvas) supaya hasil export
     *  sama persis dengan yang terlihat di preview. */
    private fun onDragText(v: View, e: MotionEvent): Boolean {
        val tx = projectManager.project.texts.firstOrNull {
            val t = playheadSec(); t >= it.start && t <= it.end
        } ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                player.pause()
                draggingText = true
                dragMoved = false
                dragStartX = e.rawX
                dragStartY = e.rawY
                // Pakai posisi render aktual (v.left/v.top), BUKAN margin:
                // teks Bawah/Tengah diposisikan gravity, margin-nya 0 —
                // kalau pakai margin, teks akan lompat ke kiri-atas saat
                // drag mulai. Kunci gravity ke TOP|START di posisi yang sama.
                dragViewLeft = v.left
                dragViewTop = v.top
                val lp = v.layoutParams as FrameLayout.LayoutParams
                lp.gravity = Gravity.TOP or Gravity.START
                lp.leftMargin = v.left
                lp.topMargin = v.top
                lp.bottomMargin = 0
                v.layoutParams = lp
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!draggingText) return false
                val dx = (e.rawX - dragStartX).toInt()
                val dy = (e.rawY - dragStartY).toInt()
                if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > 6) dragMoved = true
                movePreviewView(v, dragViewLeft + dx, dragViewTop + dy)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!draggingText) return false
                draggingText = false
                if (dragMoved) {
                    val fw = previewFrame.width.coerceAtLeast(1)
                    val fh = previewFrame.height.coerceAtLeast(1)
                    val lp = v.layoutParams as FrameLayout.LayoutParams
                    val xPct = (lp.leftMargin.toFloat() / fw * 100f).coerceIn(0f, 100f)
                    val yPct = (lp.topMargin.toFloat() / fh * 100f).coerceIn(0f, 100f)
                    val kf = tx.keyframes
                    kf.enabled = true
                    kf.x0 = xPct; kf.x1 = xPct
                    kf.y0 = yPct; kf.y1 = yPct
                    projectManager.autosave()
                    showToast(getString(R.string.toast_text_pos_saved))
                }
                return true
            }
        }
        return false
    }

    /** Geser overlay di preview dengan jari. Posisi akhir disimpan ke
     *  x/y item (atau keyframe kalau keyframe overlay aktif) dalam %
     *  canvas — sama seperti export. */
    private fun onDragOverlay(v: View, e: MotionEvent): Boolean {
        val ov = activeOverlayItem ?: return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                player.pause()
                draggingOverlay = true
                dragMoved = false
                dragStartX = e.rawX
                dragStartY = e.rawY
                dragViewLeft = v.left
                dragViewTop = v.top
                val lp = v.layoutParams as FrameLayout.LayoutParams
                lp.gravity = Gravity.TOP or Gravity.START
                lp.leftMargin = v.left
                lp.topMargin = v.top
                lp.bottomMargin = 0
                v.layoutParams = lp
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!draggingOverlay) return false
                val dx = (e.rawX - dragStartX).toInt()
                val dy = (e.rawY - dragStartY).toInt()
                if (kotlin.math.abs(dx) + kotlin.math.abs(dy) > 6) dragMoved = true
                movePreviewView(v, dragViewLeft + dx, dragViewTop + dy)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!draggingOverlay) return false
                draggingOverlay = false
                if (dragMoved) {
                    val fw = previewFrame.width.coerceAtLeast(1)
                    val fh = previewFrame.height.coerceAtLeast(1)
                    val lp = v.layoutParams as FrameLayout.LayoutParams
                    val xPct = (lp.leftMargin.toFloat() / fw * 100f).coerceIn(0f, 100f)
                    val yPct = (lp.topMargin.toFloat() / fh * 100f).coerceIn(0f, 100f)
                    val kf = ov.keyframes
                    if (kf.enabled) {
                        kf.x0 = xPct; kf.x1 = xPct
                        kf.y0 = yPct; kf.y1 = yPct
                    } else {
                        ov.x = xPct
                        ov.y = yPct
                    }
                    projectManager.autosave()
                    showToast(getString(R.string.toast_overlay_pos_saved))
                }
                return true
            }
        }
        return false
    }

    /** Pindah view di dalam previewFrame, dijepit ke dalam frame. */
    private fun movePreviewView(v: View, left: Int, top: Int) {
        val fw = previewFrame.width
        val fh = previewFrame.height
        val lp = v.layoutParams as FrameLayout.LayoutParams
        lp.gravity = Gravity.TOP or Gravity.START
        lp.leftMargin = left.coerceIn(0, maxOf(0, fw - v.width))
        lp.topMargin = top.coerceIn(0, maxOf(0, fh - v.height))
        lp.bottomMargin = 0
        v.layoutParams = lp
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
