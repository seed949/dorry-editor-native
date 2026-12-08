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
import com.dorry.videoeditor.model.ClipType
import com.dorry.videoeditor.model.OverlayItem
import java.util.Locale

class OverlayFragment : Fragment() {

    private var selectedIndex = -1
    private var populating = false
    private lateinit var adapter: OverlayAdapter

    private lateinit var tvOverlayName: TextView
    private lateinit var rowChroma: LinearLayout
    private lateinit var rowOvKf: LinearLayout
    private lateinit var etOvStart: EditText
    private lateinit var etOvEnd: EditText
    private lateinit var etOvX: EditText
    private lateinit var etOvY: EditText
    private lateinit var etOvW: EditText
    private lateinit var etOvKfX0: EditText
    private lateinit var etOvKfY0: EditText
    private lateinit var etOvKfX1: EditText
    private lateinit var etOvKfY1: EditText
    private lateinit var etOvKfO0: EditText
    private lateinit var etOvKfO1: EditText
    private lateinit var etOvKfScale0: EditText
    private lateinit var etOvKfScale1: EditText
    private lateinit var etOvKfRot0: EditText
    private lateinit var etOvKfRot1: EditText
    private lateinit var sbOvOpacity: SeekBar
    private lateinit var sbChromaSim: SeekBar
    private lateinit var sbChromaBlend: SeekBar
    private lateinit var tvOvOpacityLabel: TextView
    private lateinit var tvChromaSimLabel: TextView
    private lateinit var tvChromaBlendLabel: TextView
    private lateinit var spChromaColor: Spinner
    private lateinit var cbChroma: CheckBox
    private lateinit var cbOvKeyframe: CheckBox

    private val chromaColors = listOf("0x00FF00", "0x0000FF", "0xFF0000")

    private fun activity(): MainActivity = requireActivity() as MainActivity

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) addOverlay(uri, ClipType.IMAGE, "jpg")
    }

    private val pickVideo = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) addOverlay(uri, ClipType.VIDEO, "mp4")
    }

    private fun addOverlay(uri: android.net.Uri, type: ClipType, ext: String) {
        val pm = activity().projectManager
        val fileName = pm.importMedia(uri, ext)
        if (fileName == null) {
            Toast.makeText(requireContext(), R.string.toast_import_failed, Toast.LENGTH_SHORT).show()
            return
        }
        val item = OverlayItem(type = type, fileName = fileName, name = fileName, start = 0.0, end = 2.0)
        pm.project.overlays.add(item)
        selectedIndex = pm.project.overlays.size - 1
        activity().onProjectChanged()
        refreshList()
        refreshEditor()
        if (type == ClipType.VIDEO) {
            pm.probeMedia(fileName) { dur, _ ->
                if (dur > 0) item.end = item.start + dur
                refreshList()
                refreshEditor()
                activity().onProjectChanged()
            }
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_overlay, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        tvOverlayName = view.findViewById(R.id.tvOverlayName)
        rowChroma = view.findViewById(R.id.rowChroma)
        rowOvKf = view.findViewById(R.id.rowOvKf)
        etOvStart = view.findViewById(R.id.etOvStart)
        etOvEnd = view.findViewById(R.id.etOvEnd)
        etOvX = view.findViewById(R.id.etOvX)
        etOvY = view.findViewById(R.id.etOvY)
        etOvW = view.findViewById(R.id.etOvW)
        etOvKfX0 = view.findViewById(R.id.etOvKfX0)
        etOvKfY0 = view.findViewById(R.id.etOvKfY0)
        etOvKfX1 = view.findViewById(R.id.etOvKfX1)
        etOvKfY1 = view.findViewById(R.id.etOvKfY1)
        etOvKfO0 = view.findViewById(R.id.etOvKfO0)
        etOvKfO1 = view.findViewById(R.id.etOvKfO1)
        etOvKfScale0 = view.findViewById(R.id.etOvKfScale0)
        etOvKfScale1 = view.findViewById(R.id.etOvKfScale1)
        etOvKfRot0 = view.findViewById(R.id.etOvKfRot0)
        etOvKfRot1 = view.findViewById(R.id.etOvKfRot1)
        sbOvOpacity = view.findViewById(R.id.sbOvOpacity)
        sbChromaSim = view.findViewById(R.id.sbChromaSim)
        sbChromaBlend = view.findViewById(R.id.sbChromaBlend)
        tvOvOpacityLabel = view.findViewById(R.id.tvOvOpacityLabel)
        tvChromaSimLabel = view.findViewById(R.id.tvChromaSimLabel)
        tvChromaBlendLabel = view.findViewById(R.id.tvChromaBlendLabel)
        spChromaColor = view.findViewById(R.id.spChromaColor)
        cbChroma = view.findViewById(R.id.cbChroma)
        cbOvKeyframe = view.findViewById(R.id.cbOvKeyframe)

        val rv = view.findViewById<RecyclerView>(R.id.rvOverlays)
        rv.layoutManager = LinearLayoutManager(requireContext())
        adapter = OverlayAdapter(
            emptyList(),
            onEdit = { idx ->
                selectedIndex = idx
                refreshEditor()
                // Lompat preview ke awal overlay supaya overlay-nya kelihatan
                // dan bisa langsung di-drag di preview (v1.2.0).
                selectedItem()?.let { activity().seekPreviewTo(it.start) }
            },
            onDelete = { idx -> deleteOverlay(idx) }
        )
        rv.adapter = adapter

        view.findViewById<Button>(R.id.btnAddOverlayImage).setOnClickListener { pickImage.launch("image/*") }
        view.findViewById<Button>(R.id.btnAddOverlayVideo).setOnClickListener { pickVideo.launch("video/*") }

        spChromaColor.adapter = simpleAdapter(
            listOf(getString(R.string.chroma_green), getString(R.string.chroma_blue), getString(R.string.chroma_red))
        )
        spChromaColor.onItemSelectedListener = itemListener { applyFromControls() }

        attachSeek(sbOvOpacity) { p ->
            tvOvOpacityLabel.text = getString(R.string.opacity) + ": $p%"
        }
        attachSeek(sbChromaSim) { p ->
            tvChromaSimLabel.text = getString(R.string.similarity) + ": $p%"
        }
        attachSeek(sbChromaBlend) { p ->
            tvChromaBlendLabel.text = getString(R.string.blend) + ": $p%"
        }
        cbChroma.setOnCheckedChangeListener { _, checked ->
            rowChroma.visibility = if (checked) View.VISIBLE else View.GONE
            if (!populating) applyFromControls()
        }
        cbOvKeyframe.setOnCheckedChangeListener { _, checked ->
            rowOvKf.visibility = if (checked) View.VISIBLE else View.GONE
            if (!populating) applyFromControls()
        }
        view.findViewById<Button>(R.id.btnSaveOverlay).setOnClickListener { applyFromControls() }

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
                if (!populating) applyFromControls()
            }
        })
    }

    private fun selectedItem(): OverlayItem? {
        val overlays = activity().projectManager.project.overlays
        return if (selectedIndex in overlays.indices) overlays[selectedIndex] else null
    }

    private fun refreshList() {
        if (!::adapter.isInitialized) return
        adapter.items = activity().projectManager.project.overlays.toList()
        adapter.notifyDataSetChanged()
    }

    private fun refreshEditor() {
        if (!::tvOverlayName.isInitialized) return
        val item = selectedItem()
        populating = true
        try {
            if (item == null) {
                tvOverlayName.setText(R.string.no_overlay_selected)
                return
            }
            tvOverlayName.text = item.name.ifEmpty { item.fileName }
            etOvStart.setText(fmt(item.start))
            etOvEnd.setText(fmt(item.end))
            etOvX.setText(fmt(item.x.toDouble()))
            etOvY.setText(fmt(item.y.toDouble()))
            etOvW.setText(fmt(item.w.toDouble()))
            sbOvOpacity.progress = (item.opacity * 100).toInt().coerceIn(0, 100)
            tvOvOpacityLabel.text = getString(R.string.opacity) + ": ${(item.opacity * 100).toInt()}%"
            val chroma = item.chroma
            cbChroma.isChecked = chroma.enabled
            rowChroma.visibility = if (chroma.enabled) View.VISIBLE else View.GONE
            spChromaColor.setSelection(chromaColors.indexOf(chroma.color).takeIf { it >= 0 } ?: 0)
            sbChromaSim.progress = (chroma.similarity * 100).toInt().coerceIn(0, 100)
            sbChromaBlend.progress = (chroma.blend * 100).toInt().coerceIn(0, 100)
            tvChromaSimLabel.text = getString(R.string.similarity) + ": ${(chroma.similarity * 100).toInt()}%"
            tvChromaBlendLabel.text = getString(R.string.blend) + ": ${(chroma.blend * 100).toInt()}%"
            val kf = item.keyframes
            cbOvKeyframe.isChecked = kf.enabled
            rowOvKf.visibility = if (kf.enabled) View.VISIBLE else View.GONE
            etOvKfX0.setText(fmt(kf.x0.toDouble()))
            etOvKfY0.setText(fmt(kf.y0.toDouble()))
            etOvKfX1.setText(fmt(kf.x1.toDouble()))
            etOvKfY1.setText(fmt(kf.y1.toDouble()))
            etOvKfO0.setText(((kf.o0 * 100).toInt()).toString())
            etOvKfO1.setText(((kf.o1 * 100).toInt()).toString())
            etOvKfScale0.setText(fmt(kf.scale0.toDouble()))
            etOvKfScale1.setText(fmt(kf.scale1.toDouble()))
            etOvKfRot0.setText(fmt(kf.rot0.toDouble()))
            etOvKfRot1.setText(fmt(kf.rot1.toDouble()))
        } finally {
            populating = false
        }
    }

    private fun applyFromControls() {
        val item = selectedItem() ?: return
        if (populating) return
        item.start = parseD(etOvStart, item.start).coerceAtLeast(0.0)
        val end = parseD(etOvEnd, item.end)
        item.end = if (end > item.start) end else item.start + 0.1
        item.x = parseF(etOvX, item.x)
        item.y = parseF(etOvY, item.y)
        item.w = parseF(etOvW, item.w).coerceAtLeast(1f)
        item.opacity = (sbOvOpacity.progress / 100f).coerceIn(0f, 1f)
        val chroma = item.chroma
        chroma.enabled = cbChroma.isChecked
        chroma.color = chromaColors.getOrElse(spChromaColor.selectedItemPosition) { "0x00FF00" }
        chroma.similarity = (sbChromaSim.progress / 100.0).coerceIn(0.0, 1.0)
        chroma.blend = (sbChromaBlend.progress / 100.0).coerceIn(0.0, 1.0)
        val kf = item.keyframes
        kf.enabled = cbOvKeyframe.isChecked
        kf.x0 = parseF(etOvKfX0, kf.x0)
        kf.y0 = parseF(etOvKfY0, kf.y0)
        kf.x1 = parseF(etOvKfX1, kf.x1)
        kf.y1 = parseF(etOvKfY1, kf.y1)
        kf.o0 = (parseI(etOvKfO0, (kf.o0 * 100).toInt()) / 100f).coerceIn(0f, 1f)
        kf.o1 = (parseI(etOvKfO1, (kf.o1 * 100).toInt()) / 100f).coerceIn(0f, 1f)
        kf.scale0 = parseF(etOvKfScale0, kf.scale0).coerceAtLeast(0.1f)
        kf.scale1 = parseF(etOvKfScale1, kf.scale1).coerceAtLeast(0.1f)
        kf.rot0 = parseF(etOvKfRot0, kf.rot0)
        kf.rot1 = parseF(etOvKfRot1, kf.rot1)
        refreshList()
        activity().onProjectChanged()
    }

    private fun deleteOverlay(idx: Int) {
        val overlays = activity().projectManager.project.overlays
        if (idx !in overlays.indices) return
        overlays.removeAt(idx)
        if (selectedIndex >= overlays.size) selectedIndex = overlays.size - 1
        activity().onProjectChanged()
        refreshList()
        refreshEditor()
    }

    private fun parseD(et: EditText, def: Double): Double = et.text.toString().toDoubleOrNull() ?: def
    private fun parseF(et: EditText, def: Float): Float = et.text.toString().toFloatOrNull() ?: def
    private fun parseI(et: EditText, def: Int): Int = et.text.toString().toIntOrNull() ?: def
    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
}
