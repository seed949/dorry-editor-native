package com.dorry.videoeditor.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Spinner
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
import com.dorry.videoeditor.model.KenBurns
import com.dorry.videoeditor.model.Transition
import java.util.Locale
import java.util.UUID

class ClipFragment : Fragment() {

    private var populating = false
    private lateinit var listAdapter: ClipListAdapter

    private lateinit var rvClips: RecyclerView
    private lateinit var tvClipName: TextView
    private lateinit var rowTrim: LinearLayout
    private lateinit var rowDuration: LinearLayout
    private lateinit var rowFreezeDur: LinearLayout
    private lateinit var etTrimStart: EditText
    private lateinit var etTrimEnd: EditText
    private lateinit var etClipDuration: EditText
    private lateinit var etFreezeDur: EditText
    private lateinit var sbSpeed: SeekBar
    private lateinit var sbVolume: SeekBar
    private lateinit var sbBrightness: SeekBar
    private lateinit var sbContrast: SeekBar
    private lateinit var sbSaturation: SeekBar
    private lateinit var sbTemp: SeekBar
    private lateinit var tvSpeedLabel: TextView
    private lateinit var tvVolumeLabel: TextView
    private lateinit var tvBrightnessLabel: TextView
    private lateinit var tvContrastLabel: TextView
    private lateinit var tvSaturationLabel: TextView
    private lateinit var tvTempLabel: TextView
    private lateinit var spTransition: Spinner
    private lateinit var spKenBurns: Spinner
    private lateinit var cbReverse: CheckBox
    private lateinit var cbFreeze: CheckBox
    private lateinit var cbBlurBg: CheckBox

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

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_clip, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        rvClips = view.findViewById(R.id.rvClips)
        tvClipName = view.findViewById(R.id.tvClipName)
        rowTrim = view.findViewById(R.id.rowTrim)
        rowDuration = view.findViewById(R.id.rowDuration)
        rowFreezeDur = view.findViewById(R.id.rowFreezeDur)
        etTrimStart = view.findViewById(R.id.etTrimStart)
        etTrimEnd = view.findViewById(R.id.etTrimEnd)
        etClipDuration = view.findViewById(R.id.etClipDuration)
        etFreezeDur = view.findViewById(R.id.etFreezeDur)
        sbSpeed = view.findViewById(R.id.sbSpeed)
        sbVolume = view.findViewById(R.id.sbVolume)
        sbBrightness = view.findViewById(R.id.sbBrightness)
        sbContrast = view.findViewById(R.id.sbContrast)
        sbSaturation = view.findViewById(R.id.sbSaturation)
        sbTemp = view.findViewById(R.id.sbTemp)
        tvSpeedLabel = view.findViewById(R.id.tvSpeedLabel)
        tvVolumeLabel = view.findViewById(R.id.tvVolumeLabel)
        tvBrightnessLabel = view.findViewById(R.id.tvBrightnessLabel)
        tvContrastLabel = view.findViewById(R.id.tvContrastLabel)
        tvSaturationLabel = view.findViewById(R.id.tvSaturationLabel)
        tvTempLabel = view.findViewById(R.id.tvTempLabel)
        spTransition = view.findViewById(R.id.spTransition)
        spKenBurns = view.findViewById(R.id.spKenBurns)
        cbReverse = view.findViewById(R.id.cbReverse)
        cbFreeze = view.findViewById(R.id.cbFreeze)
        cbBlurBg = view.findViewById(R.id.cbBlurBg)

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

        spTransition.adapter = simpleAdapter(
            listOf(getString(R.string.transition_cut), getString(R.string.transition_fade), getString(R.string.transition_dissolve))
        )
        spKenBurns.adapter = simpleAdapter(
            listOf(getString(R.string.kenburns_none), getString(R.string.kenburns_in), getString(R.string.kenburns_out))
        )

        // SeekBar: label ikut berubah saat digeser, nilai disimpan saat dilepas.
        attachSeek(sbSpeed) { p ->
            tvSpeedLabel.text = getString(R.string.speed) + ": " + String.format(Locale.US, "%.2fx", (p + 50) / 100.0)
        }
        attachSeek(sbVolume) { p ->
            tvVolumeLabel.text = getString(R.string.volume) + ": $p%"
        }
        attachSeek(sbBrightness) { p ->
            tvBrightnessLabel.text = getString(R.string.brightness) + ": ${p - 100}"
        }
        attachSeek(sbContrast) { p ->
            tvContrastLabel.text = getString(R.string.contrast) + ": ${p}%"
        }
        attachSeek(sbSaturation) { p ->
            tvSaturationLabel.text = getString(R.string.saturation) + ": ${p}%"
        }
        attachSeek(sbTemp) { p ->
            tvTempLabel.text = getString(R.string.temperature) + ": ${p - 100}"
        }

        spTransition.onItemSelectedListener = itemListener { applyClipFromControls() }
        spKenBurns.onItemSelectedListener = itemListener { applyClipFromControls() }
        cbReverse.setOnCheckedChangeListener { _, _ -> if (!populating) applyClipFromControls() }
        cbFreeze.setOnCheckedChangeListener { _, checked ->
            rowFreezeDur.visibility = if (checked) View.VISIBLE else View.GONE
            if (!populating) applyClipFromControls()
        }
        cbBlurBg.setOnCheckedChangeListener { _, _ -> if (!populating) applyClipFromControls() }

        view.findViewById<Button>(R.id.btnSaveClip).setOnClickListener { applyClipFromControls() }
        view.findViewById<Button>(R.id.btnSplit).setOnClickListener { splitAtPlayhead() }
        view.findViewById<Button>(R.id.btnMoveUp).setOnClickListener { moveClip(-1) }
        view.findViewById<Button>(R.id.btnMoveDown).setOnClickListener { moveClip(1) }
        view.findViewById<Button>(R.id.btnDeleteClip).setOnClickListener {
            deleteClip(activity().selectedClipIndex)
        }

        refreshList()
        refreshEditor()
    }

    override fun onResume() {
        super.onResume()
        refreshList()
        refreshEditor()
    }

    private fun simpleAdapter(items: List<String>): ArrayAdapter<String> {
        val a = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_item, items)
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        return a
    }

    private fun itemListener(onPick: () -> Unit): AdapterView.OnItemSelectedListener =
        object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>, v: View?, pos: Int, id: Long) {
                if (!populating) onPick()
            }
            override fun onNothingSelected(parent: AdapterView<*>) {}
        }

    private fun attachSeek(sb: SeekBar, onMove: (Int) -> Unit) {
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                if (fromUser) onMove(p)
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {
                if (!populating) applyClipFromControls()
            }
        })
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
                etFreezeDur.setText("")
                return
            }
            tvClipName.text = clip.name.ifEmpty { clip.fileName }
            val isImage = clip.type == ClipType.IMAGE
            rowTrim.visibility = if (isImage) View.GONE else View.VISIBLE
            rowDuration.visibility = if (isImage) View.VISIBLE else View.GONE
            etTrimStart.setText(fmt(clip.start))
            etTrimEnd.setText(fmt(if (clip.end > 0) clip.end else clip.mediaDuration))
            etClipDuration.setText(fmt(clip.duration))
            etFreezeDur.setText(fmt(clip.freezeDur))
            sbSpeed.progress = ((clip.speed * 100).toInt() - 50).coerceIn(0, 150)
            sbVolume.progress = clip.volume.coerceIn(0, 150)
            sbBrightness.progress = ((clip.brightness * 100).toInt() + 100).coerceIn(0, 200)
            sbContrast.progress = (clip.contrast * 100).toInt().coerceIn(0, 200)
            sbSaturation.progress = (clip.saturation * 100).toInt().coerceIn(0, 200)
            sbTemp.progress = (clip.temperature + 100).coerceIn(0, 200)
            tvSpeedLabel.text = getString(R.string.speed) + ": " + String.format(Locale.US, "%.2fx", clip.speed)
            tvVolumeLabel.text = getString(R.string.volume) + ": ${clip.volume}%"
            tvBrightnessLabel.text = getString(R.string.brightness) + ": ${(clip.brightness * 100).toInt()}"
            tvContrastLabel.text = getString(R.string.contrast) + ": ${(clip.contrast * 100).toInt()}%"
            tvSaturationLabel.text = getString(R.string.saturation) + ": ${(clip.saturation * 100).toInt()}%"
            tvTempLabel.text = getString(R.string.temperature) + ": ${clip.temperature}"
            spTransition.setSelection(
                when (clip.transition) { Transition.CUT -> 0; Transition.FADE -> 1; Transition.DISSOLVE -> 2 }
            )
            spKenBurns.setSelection(
                when (clip.kenburns) { KenBurns.NONE -> 0; KenBurns.ZOOM_IN -> 1; KenBurns.ZOOM_OUT -> 2 }
            )
            cbReverse.isChecked = clip.reverse
            cbFreeze.isChecked = clip.freeze
            rowFreezeDur.visibility = if (clip.freeze) View.VISIBLE else View.GONE
            cbBlurBg.isChecked = clip.blurBg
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
        clip.speed = ((sbSpeed.progress + 50) / 100.0).coerceIn(0.5, 2.0)
        clip.volume = sbVolume.progress.coerceIn(0, 150)
        clip.brightness = (sbBrightness.progress - 100) / 100.0
        clip.contrast = sbContrast.progress / 100.0
        clip.saturation = sbSaturation.progress / 100.0
        clip.temperature = (sbTemp.progress - 100).coerceIn(-100, 100)
        clip.transition = when (spTransition.selectedItemPosition) {
            1 -> Transition.FADE
            2 -> Transition.DISSOLVE
            else -> Transition.CUT
        }
        clip.kenburns = when (spKenBurns.selectedItemPosition) {
            1 -> KenBurns.ZOOM_IN
            2 -> KenBurns.ZOOM_OUT
            else -> KenBurns.NONE
        }
        clip.reverse = cbReverse.isChecked
        clip.freeze = cbFreeze.isChecked
        clip.freezeDur = parseD(etFreezeDur, clip.freezeDur).coerceAtLeast(0.1)
        clip.blurBg = cbBlurBg.isChecked
        refreshList()
        activity().onProjectChanged()
    }

    private fun splitAtPlayhead() {
        val project = activity().projectManager.project
        val idx = activity().selectedClipIndex
        if (idx !in project.clips.indices) {
            Toast.makeText(requireContext(), R.string.toast_select_clip_first, Toast.LENGTH_SHORT).show()
            return
        }
        val clip = project.clips[idx]
        if (clip.type == ClipType.IMAGE) {
            Toast.makeText(requireContext(), R.string.toast_image_no_split, Toast.LENGTH_SHORT).show()
            return
        }
        if (clip.freeze) {
            Toast.makeText(requireContext(), R.string.toast_freeze_no_split, Toast.LENGTH_SHORT).show()
            return
        }
        val starts = FilterGraph.clipStartTimes(project)
        val playhead = activity().playheadSec()
        val start = starts[idx]
        val eff = FilterGraph.clipEffDur(clip)
        val offset = playhead - start
        if (offset <= 0.1 || offset >= eff - 0.1) {
            Toast.makeText(requireContext(), R.string.toast_no_clip_split, Toast.LENGTH_SHORT).show()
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
        activity().selectedClipIndex = idx + 1
        activity().onProjectChanged()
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
            holder.tvName.text = clip.name.ifEmpty { clip.fileName }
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
