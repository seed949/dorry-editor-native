package com.dorry.videoeditor.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.dorry.videoeditor.R
import com.dorry.videoeditor.export.FilterGraph
import com.dorry.videoeditor.model.Clip
import com.dorry.videoeditor.model.ClipType
import java.util.Locale

/**
 * Panel Potong: import video/foto, daftar klip, trim awal/akhir (video),
 * durasi foto, volume klip, Simpan, Split, Naik, Turun, Hapus.
 * Kecepatan pindah ke SpeedFragment, filter warna ke FilterFragment,
 * transisi/reverse/freeze/Ken Burns/blur ke EffectsFragment.
 */
class ClipFragment : Fragment() {

    private var populating = false
    private lateinit var listAdapter: ClipListAdapter

    private lateinit var rvClips: RecyclerView
    private lateinit var tvClipName: TextView
    private lateinit var rowTrim: LinearLayout
    private lateinit var rowDuration: LinearLayout
    private lateinit var etTrimStart: EditText
    private lateinit var etTrimEnd: EditText
    private lateinit var etClipDuration: EditText
    private lateinit var sbVolume: SeekBar
    private lateinit var tvVolumeLabel: TextView

    private fun activity(): MainActivity = requireActivity() as MainActivity

    private val pickVideo = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        val pm = activity().projectManager
        val fileName = pm.importMedia(uri, "mp4")
        if (fileName == null) {
            Toast.makeText(requireContext(), R.string.toast_import_failed, Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        val clip = Clip(
            type = ClipType.VIDEO, fileName = fileName, name = fileName,
            start = 0.0, end = 0.0, mediaDuration = 0.0
        )
        pm.project.clips.add(clip)
        activity().selectedClipIndex = pm.project.clips.size - 1
        activity().onProjectChanged()
        refreshList()
        refreshEditor()
        pm.probeMedia(fileName) { dur, hasAudio ->
            clip.mediaDuration = dur
            clip.hasAudio = hasAudio
            if (clip.end <= 0.0) clip.end = dur
            refreshList()
            refreshEditor()
            activity().onProjectChanged()
        }
    }

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        val pm = activity().projectManager
        val fileName = pm.importMedia(uri, "jpg")
        if (fileName == null) {
            Toast.makeText(requireContext(), R.string.toast_import_failed, Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        val clip = Clip(
            type = ClipType.IMAGE, fileName = fileName, name = fileName, duration = 3.0
        )
        pm.project.clips.add(clip)
        activity().selectedClipIndex = pm.project.clips.size - 1
        activity().onProjectChanged()
        refreshList()
        refreshEditor()
    }

    // Ganti media klip terpilih di tempat (dipakai slot kosong template
    // v1.3.0): durasi/trim/speed/transisi klip dipertahankan, hanya file
    // + jenisnya yang diganti. Foto pengganti video memakai durasi lama
    // klip foto (atau 3 dtk kalau klip lama video).
    private val pickReplaceVideo = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        val clip = selectedClip() ?: return@registerForActivityResult
        val pm = activity().projectManager
        val fileName = pm.importMedia(uri, "mp4")
        if (fileName == null) {
            Toast.makeText(requireContext(), R.string.toast_import_failed, Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        clip.type = ClipType.VIDEO
        clip.fileName = fileName
        clip.name = fileName
        clip.start = 0.0
        clip.end = 0.0
        clip.mediaDuration = 0.0
        clip.hasAudio = false
        activity().onProjectChanged()
        refreshList()
        refreshEditor()
        pm.probeMedia(fileName) { dur, hasAudio ->
            clip.mediaDuration = dur
            clip.hasAudio = hasAudio
            if (clip.end <= 0.0) clip.end = dur
            refreshList()
            refreshEditor()
            activity().onProjectChanged()
        }
    }

    private val pickReplacePhoto = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        val clip = selectedClip() ?: return@registerForActivityResult
        val pm = activity().projectManager
        val fileName = pm.importMedia(uri, "jpg")
        if (fileName == null) {
            Toast.makeText(requireContext(), R.string.toast_import_failed, Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        val oldDuration = if (clip.type == ClipType.IMAGE) clip.duration else 3.0
        clip.type = ClipType.IMAGE
        clip.fileName = fileName
        clip.name = fileName
        clip.duration = oldDuration
        clip.start = 0.0
        clip.end = 0.0
        clip.mediaDuration = 0.0
        clip.hasAudio = false
        activity().onProjectChanged()
        refreshList()
        refreshEditor()
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_clip, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        rvClips = view.findViewById(R.id.rvClips)
        tvClipName = view.findViewById(R.id.tvClipName)
        rowTrim = view.findViewById(R.id.rowTrim)
        rowDuration = view.findViewById(R.id.rowDuration)
        etTrimStart = view.findViewById(R.id.etTrimStart)
        etTrimEnd = view.findViewById(R.id.etTrimEnd)
        etClipDuration = view.findViewById(R.id.etClipDuration)
        sbVolume = view.findViewById(R.id.sbVolume)
        tvVolumeLabel = view.findViewById(R.id.tvVolumeLabel)

        rvClips.layoutManager = LinearLayoutManager(requireContext())
        listAdapter = ClipListAdapter(
            emptyList(),
            onEdit = { idx ->
                activity().selectedClipIndex = idx
                refreshList()
                refreshEditor()
                activity().refreshPreview()
            },
            onDelete = { idx -> deleteClip(idx) }
        )
        rvClips.adapter = listAdapter

        view.findViewById<Button>(R.id.btnAddVideo).setOnClickListener { pickVideo.launch("video/*") }
        view.findViewById<Button>(R.id.btnAddPhoto).setOnClickListener { pickPhoto.launch("image/*") }
        view.findViewById<Button>(R.id.btnReplaceVideo).setOnClickListener {
            if (selectedClip() == null) {
                Toast.makeText(requireContext(), R.string.toast_select_clip_first, Toast.LENGTH_SHORT).show()
            } else {
                pickReplaceVideo.launch("video/*")
            }
        }
        view.findViewById<Button>(R.id.btnReplacePhoto).setOnClickListener {
            if (selectedClip() == null) {
                Toast.makeText(requireContext(), R.string.toast_select_clip_first, Toast.LENGTH_SHORT).show()
            } else {
                pickReplacePhoto.launch("image/*")
            }
        }

        // SeekBar: label ikut berubah saat digeser, nilai disimpan saat dilepas.
        sbVolume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                if (fromUser) tvVolumeLabel.text = getString(R.string.volume) + ": $p%"
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {
                if (!populating) applyClipFromControls()
            }
        })

        view.findViewById<Button>(R.id.btnSaveClip).setOnClickListener { applyClipFromControls() }
        view.findViewById<Button>(R.id.btnSplit).setOnClickListener { splitAtPlayhead() }
        view.findViewById<Button>(R.id.btnMoveUp).setOnClickListener { moveClip(-1) }
        view.findViewById<Button>(R.id.btnMoveDown).setOnClickListener { moveClip(1) }
        view.findViewById<Button>(R.id.btnDeleteClip).setOnClickListener {
            activity().deleteSelectedClip()
            refreshList()
            refreshEditor()
        }

        refreshList()
        refreshEditor()
    }

    override fun onResume() {
        super.onResume()
        refreshList()
        refreshEditor()
    }

    private fun selectedClip(): Clip? {
        val clips = activity().projectManager.project.clips
        val i = activity().selectedClipIndex
        return if (i in clips.indices) clips[i] else null
    }

    private fun refreshList() {
        if (!::listAdapter.isInitialized) return
        listAdapter.items = activity().projectManager.project.clips.toList()
        listAdapter.selectedIndex = activity().selectedClipIndex
        listAdapter.notifyDataSetChanged()
    }

    private fun refreshEditor() {
        if (!::tvClipName.isInitialized) return
        val clip = selectedClip()
        populating = true
        try {
            if (clip == null) {
                tvClipName.setText(R.string.no_clip_selected)
                etTrimStart.setText("")
                etTrimEnd.setText("")
                etClipDuration.setText("")
                return
            }
            tvClipName.text = displayClipName(clip, activity().selectedClipIndex)
            val isImage = clip.type == ClipType.IMAGE
            rowTrim.visibility = if (isImage) View.GONE else View.VISIBLE
            rowDuration.visibility = if (isImage) View.VISIBLE else View.GONE
            etTrimStart.setText(fmt(clip.start))
            etTrimEnd.setText(fmt(if (clip.end > 0) clip.end else clip.mediaDuration))
            etClipDuration.setText(fmt(clip.duration))
            sbVolume.progress = clip.volume.coerceIn(0, 150)
            tvVolumeLabel.text = getString(R.string.volume) + ": ${clip.volume}%"
        } finally {
            populating = false
        }
    }

    /** Baca semua kontrol editor ke klip terpilih, lalu autosave + refresh. */
    private fun applyClipFromControls() {
        val clip = selectedClip() ?: return
        if (populating) return
        if (clip.type == ClipType.VIDEO) {
            clip.start = parseD(etTrimStart, clip.start).coerceAtLeast(0.0)
            val end = parseD(etTrimEnd, if (clip.end > 0) clip.end else clip.mediaDuration)
            clip.end = if (end > clip.start) end else clip.start + 0.1
        } else {
            clip.duration = parseD(etClipDuration, clip.duration).coerceAtLeast(0.1)
        }
        clip.volume = sbVolume.progress.coerceIn(0, 150)
        refreshList()
        activity().onProjectChanged()
    }

    private fun splitAtPlayhead() {
        // Logika di MainActivity.splitSelectedClipAtPlayhead() (dipakai juga
        // toolbar klip) — di sini tinggal refresh panel setelahnya.
        activity().splitSelectedClipAtPlayhead()
        refreshList()
        refreshEditor()
    }

    private fun moveClip(delta: Int) {
        val clips = activity().projectManager.project.clips
        val idx = activity().selectedClipIndex
        val target = idx + delta
        if (idx !in clips.indices || target !in clips.indices) return
        val tmp = clips[idx]
        clips[idx] = clips[target]
        clips[target] = tmp
        activity().selectedClipIndex = target
        activity().onProjectChanged()
        refreshList()
        refreshEditor()
    }

    private fun deleteClip(idx: Int) {
        val clips = activity().projectManager.project.clips
        if (idx !in clips.indices) return
        clips.removeAt(idx)
        val act = activity()
        if (act.selectedClipIndex >= clips.size) act.selectedClipIndex = clips.size - 1
        act.onProjectChanged()
        refreshList()
        refreshEditor()
    }

    private fun parseD(et: EditText, def: Double): Double =
        et.text.toString().toDoubleOrNull() ?: def

    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)

    /** Adapter daftar klip vertikal (nama + info + Edit/Hapus). */
    private class ClipListAdapter(
        var items: List<Clip>,
        val onEdit: (Int) -> Unit,
        val onDelete: (Int) -> Unit
    ) : RecyclerView.Adapter<ClipListAdapter.ViewHolder>() {
        var selectedIndex: Int = -1

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val tvName: TextView = view.findViewById(R.id.tvItemName)
            val tvInfo: TextView = view.findViewById(R.id.tvItemInfo)
            val btnEdit: Button = view.findViewById(R.id.btnItemEdit)
            val btnDelete: Button = view.findViewById(R.id.btnItemDelete)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_text, parent, false)
            return ViewHolder(view)
        }

        override fun getItemCount(): Int = items.size

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val clip = items[position]
            holder.tvName.text = displayClipName(clip, position)
            val kind = if (clip.type == ClipType.VIDEO) "Video" else "Foto"
            val eff = FilterGraph.clipEffDur(clip)
            val mark = if (position == selectedIndex) " ●" else ""
            holder.tvInfo.text = String.format(
                Locale.US, "%s - %.1f dtk - %.2fx%s", kind, eff, clip.speed, mark
            )
            holder.btnEdit.setOnClickListener { onEdit(position) }
            holder.btnDelete.setOnClickListener { onDelete(position) }
        }
    }
}
