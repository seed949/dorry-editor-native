package com.dorry.videoeditor.ui

import android.Manifest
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
import com.dorry.videoeditor.audio.VoiceRecorder
import com.dorry.videoeditor.model.MusicItem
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
