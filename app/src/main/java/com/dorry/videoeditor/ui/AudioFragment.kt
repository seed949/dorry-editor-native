package com.dorry.videoeditor.ui

import android.Manifest
import android.media.MediaMetadataRetriever
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.dorry.videoeditor.R
import com.dorry.videoeditor.audio.SilenceCaption
import com.dorry.videoeditor.audio.VoiceRecorder
import com.dorry.videoeditor.model.ClipType
import com.dorry.videoeditor.model.MusicItem
import com.dorry.videoeditor.model.TextItem
import java.io.File
import java.util.Locale

class AudioFragment : Fragment() {

    private var selectedIndex = -1
    private var populating = false
    private lateinit var adapter: AudioAdapter
    private val recorder = VoiceRecorder()

    private lateinit var btnRecord: Button
    private lateinit var tvAudioName: TextView
    private lateinit var tvAudioVolLabel: TextView
    private lateinit var sbAudioVolume: SeekBar
    private lateinit var etFadeIn: EditText
    private lateinit var etFadeOut: EditText

    private fun activity(): MainActivity = requireActivity() as MainActivity

    private val pickMusic = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        val pm = activity().projectManager
        val fileName = pm.importMedia(uri, "m4a")
        if (fileName == null) {
            Toast.makeText(requireContext(), R.string.toast_import_failed, Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        val item = MusicItem(fileName = fileName, name = fileName, kind = "music", volume = 80)
        pm.project.music.add(item)
        selectedIndex = pm.project.music.size - 1
        activity().onProjectChanged()
        refreshList()
        refreshEditor()
    }

    private val requestRecordAudio =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startRecording() else {
                Toast.makeText(requireContext(), R.string.toast_record_denied, Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_audio, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        btnRecord = view.findViewById(R.id.btnRecord)
        tvAudioName = view.findViewById(R.id.tvAudioName)
        tvAudioVolLabel = view.findViewById(R.id.tvAudioVolLabel)
        sbAudioVolume = view.findViewById(R.id.sbAudioVolume)
        etFadeIn = view.findViewById(R.id.etFadeIn)
        etFadeOut = view.findViewById(R.id.etFadeOut)

        val rv = view.findViewById<RecyclerView>(R.id.rvAudio)
        rv.layoutManager = LinearLayoutManager(requireContext())
        adapter = AudioAdapter(
            emptyList(),
            onEdit = { idx -> selectedIndex = idx; refreshEditor() },
            onDelete = { idx -> deleteTrack(idx) }
        )
        rv.adapter = adapter

        view.findViewById<Button>(R.id.btnAddMusic).setOnClickListener { pickMusic.launch("audio/*") }
        view.findViewById<Button>(R.id.btnAutoCaption).setOnClickListener { autoCaption() }
        btnRecord.setOnClickListener {
            if (recorder.isRecording) stopRecording() else {
                requestRecordAudio.launch(Manifest.permission.RECORD_AUDIO)
            }
        }

        sbAudioVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                if (fromUser) tvAudioVolLabel.text = getString(R.string.volume) + ": $p%"
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {
                if (!populating) applyFromControls()
            }
        })
        view.findViewById<Button>(R.id.btnSaveAudio).setOnClickListener { applyFromControls() }

        refreshList()
        refreshEditor()
    }

    override fun onResume() {
        super.onResume()
        refreshList()
        refreshEditor()
    }

    override fun onPause() {
        super.onPause()
        // Jangan biarkan rekaman jalan saat fragment ditinggalkan.
        if (recorder.isRecording) {
            recorder.cancel()
            updateRecordButton()
        }
    }

    /**
     * Auto caption v1.3.0: deteksi segmen bicara dari jeda suara
     * (SilenceCaption, ffmpeg silencedetect) lalu buat 1 item caption
     * per segmen dengan teks placeholder "[isi teks N]" — user yang isi
     * teksnya di panel Teks. Sumber audio: voiceover dulu, lalu musik,
     * lalu klip video pertama yang punya audio. BUKAN transkripsi.
     */
    private fun autoCaption() {
        val pm = activity().projectManager
        val project = pm.project
        val music = project.music
        val source: File? =
            music.firstOrNull { it.kind == "voiceover" }?.let { pm.mediaFile(it.fileName) }
                ?: music.firstOrNull()?.let { pm.mediaFile(it.fileName) }
                ?: project.clips.firstOrNull { it.type == ClipType.VIDEO && it.hasAudio }
                    ?.let { pm.mediaFile(it.fileName) }
        if (source == null || !source.exists()) {
            Toast.makeText(requireContext(), R.string.autocap_no_audio, Toast.LENGTH_SHORT).show()
            return
        }
        val durationSec = try {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(source.absolutePath)
                val ms = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION
                )?.toLongOrNull() ?: 0L
                ms / 1000.0
            } finally {
                try { retriever.release() } catch (_: Exception) {}
            }
        } catch (_: Exception) {
            0.0
        }
        if (durationSec <= 0.0) {
            Toast.makeText(requireContext(), R.string.autocap_no_audio, Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(requireContext(), R.string.autocap_running, Toast.LENGTH_SHORT).show()
        SilenceCaption.detectSegments(source, durationSec) { segments ->
            if (!isAdded) return@detectSegments
            if (segments == null) {
                Toast.makeText(requireContext(), R.string.autocap_failed, Toast.LENGTH_SHORT).show()
                return@detectSegments
            }
            if (segments.isEmpty()) {
                Toast.makeText(requireContext(), R.string.autocap_empty, Toast.LENGTH_SHORT).show()
                return@detectSegments
            }
            val total = com.dorry.videoeditor.export.FilterGraph.totalDuration(project)
            segments.forEachIndexed { i, (s, e) ->
                // Caption tidak boleh melewati durasi proyek (kalau sumber
                // audio lebih panjang dari video).
                val end = if (total > 0) minOf(e, total) else e
                if (end - s < 0.3) return@forEachIndexed
                project.texts.add(
                    TextItem(
                        text = "[isi teks ${i + 1}]",
                        start = s, end = end,
                        pos = com.dorry.videoeditor.model.TextPos.BOTTOM,
                        sizePct = 5f, color = android.graphics.Color.WHITE
                    )
                )
            }
            activity().onProjectChanged()
            Toast.makeText(
                requireContext(),
                getString(R.string.autocap_done, segments.size),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun startRecording() {
        val tmp = File(requireContext().cacheDir, "vo_tmp.m4a")
        if (tmp.exists()) tmp.delete()
        if (!recorder.start(tmp)) {
            Toast.makeText(requireContext(), R.string.toast_record_failed, Toast.LENGTH_SHORT).show()
            return
        }
        updateRecordButton()
    }

    private fun stopRecording() {
        val file = recorder.stop()
        updateRecordButton()
        if (file == null) {
            Toast.makeText(requireContext(), R.string.toast_record_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val pm = activity().projectManager
        val fileName = pm.importFile(file, "m4a")
        if (fileName == null) {
            Toast.makeText(requireContext(), R.string.toast_import_failed, Toast.LENGTH_SHORT).show()
            return
        }
        val item = MusicItem(
            fileName = fileName,
            name = "Voiceover " + String.format(Locale.US, "%tT", System.currentTimeMillis()),
            kind = "voiceover", volume = 100
        )
        pm.project.music.add(item)
        selectedIndex = pm.project.music.size - 1
        activity().onProjectChanged()
        refreshList()
        refreshEditor()
        Toast.makeText(requireContext(), R.string.toast_record_saved, Toast.LENGTH_SHORT).show()
    }

    private fun updateRecordButton() {
        if (!::btnRecord.isInitialized) return
        btnRecord.setText(
            if (recorder.isRecording) R.string.stop_record else R.string.record_voiceover
        )
    }

    private fun selectedItem(): MusicItem? {
        val music = activity().projectManager.project.music
        return if (selectedIndex in music.indices) music[selectedIndex] else null
    }

    private fun refreshList() {
        if (!::adapter.isInitialized) return
        adapter.items = activity().projectManager.project.music.toList()
        adapter.notifyDataSetChanged()
    }

    private fun refreshEditor() {
        if (!::tvAudioName.isInitialized) return
        val item = selectedItem()
        populating = true
        try {
            if (item == null) {
                tvAudioName.setText(R.string.no_track_selected)
                etFadeIn.setText("")
                etFadeOut.setText("")
                return
            }
            tvAudioName.text = item.name.ifEmpty { item.fileName }
            sbAudioVolume.progress = item.volume.coerceIn(0, 150)
            tvAudioVolLabel.text = getString(R.string.volume) + ": ${item.volume}%"
            etFadeIn.setText(fmt(item.fadeIn))
            etFadeOut.setText(fmt(item.fadeOut))
        } finally {
            populating = false
        }
    }

    private fun applyFromControls() {
        val item = selectedItem() ?: return
        if (populating) return
        item.volume = sbAudioVolume.progress.coerceIn(0, 150)
        item.fadeIn = parseD(etFadeIn, item.fadeIn).coerceAtLeast(0.0)
        item.fadeOut = parseD(etFadeOut, item.fadeOut).coerceAtLeast(0.0)
        refreshList()
        activity().onProjectChanged()
    }

    private fun deleteTrack(idx: Int) {
        val music = activity().projectManager.project.music
        if (idx !in music.indices) return
        music.removeAt(idx)
        if (selectedIndex >= music.size) selectedIndex = music.size - 1
        activity().onProjectChanged()
        refreshList()
        refreshEditor()
    }

    private fun parseD(et: EditText, def: Double): Double = et.text.toString().toDoubleOrNull() ?: def
    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
}
