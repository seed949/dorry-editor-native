package com.dorry.videoeditor.ui

import android.graphics.Color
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
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.dorry.videoeditor.R
import com.dorry.videoeditor.model.TextItem
import com.dorry.videoeditor.model.TextPos
import java.util.Locale

class TextFragment : Fragment() {

    private var selectedIndex = -1
    private var populating = false
    private lateinit var adapter: TextAdapter

    private lateinit var tvTextName: TextView
    private lateinit var rowTextKf: LinearLayout
    private lateinit var etTextContent: EditText
    private lateinit var etTextStart: EditText
    private lateinit var etTextEnd: EditText
    private lateinit var etKfX0: EditText
    private lateinit var etKfY0: EditText
    private lateinit var etKfX1: EditText
    private lateinit var etKfY1: EditText
    private lateinit var etKfO0: EditText
    private lateinit var etKfO1: EditText
    private lateinit var spTextPos: Spinner
    private lateinit var spTextColor: Spinner
    private lateinit var spTextAnim: Spinner
    private lateinit var sbTextSize: SeekBar
    private lateinit var tvSizeLabel: TextView
    private lateinit var cbTextKeyframe: CheckBox

    private val colors = listOf(
        Color.WHITE, Color.YELLOW, Color.RED, Color.GREEN, Color.CYAN, Color.BLACK
    )

    private fun activity(): MainActivity = requireActivity() as MainActivity

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_text, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        tvTextName = view.findViewById(R.id.tvTextName)
        rowTextKf = view.findViewById(R.id.rowTextKf)
        etTextContent = view.findViewById(R.id.etTextContent)
        etTextStart = view.findViewById(R.id.etTextStart)
        etTextEnd = view.findViewById(R.id.etTextEnd)
        etKfX0 = view.findViewById(R.id.etKfX0)
        etKfY0 = view.findViewById(R.id.etKfY0)
        etKfX1 = view.findViewById(R.id.etKfX1)
        etKfY1 = view.findViewById(R.id.etKfY1)
        etKfO0 = view.findViewById(R.id.etKfO0)
        etKfO1 = view.findViewById(R.id.etKfO1)
        spTextPos = view.findViewById(R.id.spTextPos)
        spTextColor = view.findViewById(R.id.spTextColor)
        spTextAnim = view.findViewById(R.id.spTextAnim)
        sbTextSize = view.findViewById(R.id.sbTextSize)
        tvSizeLabel = view.findViewById(R.id.tvSizeLabel)
        cbTextKeyframe = view.findViewById(R.id.cbTextKeyframe)

        val rv = view.findViewById<RecyclerView>(R.id.rvTexts)
        rv.layoutManager = LinearLayoutManager(requireContext())
        adapter = TextAdapter(
            emptyList(),
            onEdit = { idx ->
                selectedIndex = idx
                refreshEditor()
                // Lompat preview ke awal teks supaya teksnya kelihatan dan
                // bisa langsung di-drag di preview (v1.2.0).
                selectedItem()?.let { activity().seekPreviewTo(it.start) }
            },
            onDelete = { idx -> deleteText(idx) }
        )
        rv.adapter = adapter

        view.findViewById<Button>(R.id.btnAddText).setOnClickListener {
            val item = TextItem(text = "Teks baru", start = 0.0, end = 2.0)
            val texts = activity().projectManager.project.texts
            texts.add(item)
            selectedIndex = texts.size - 1
            activity().onProjectChanged()
            refreshList()
            refreshEditor()
        }

        spTextPos.adapter = simpleAdapter(
            listOf(getString(R.string.pos_bottom), getString(R.string.pos_center), getString(R.string.pos_top))
        )
        spTextColor.adapter = simpleAdapter(
            listOf(
                getString(R.string.color_white), getString(R.string.color_yellow),
                getString(R.string.color_red), getString(R.string.color_green),
                getString(R.string.color_cyan), getString(R.string.color_black)
            )
        )
        spTextPos.onItemSelectedListener = itemListener { applyFromControls() }
        spTextColor.onItemSelectedListener = itemListener { applyFromControls() }
        // Animasi teks preset v1.3.0 (sekali ketuk, dari keyframe).
        spTextAnim.adapter = simpleAdapter(
            listOf(
                getString(R.string.anim_none), getString(R.string.anim_fade),
                getString(R.string.anim_slide_up), getString(R.string.anim_pop),
                getString(R.string.anim_typewriter)
            )
        )
        spTextAnim.onItemSelectedListener = itemListener { applyFromControls() }
        sbTextSize.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                if (fromUser) tvSizeLabel.text = getString(R.string.font_size) + ": ${p + 3}%"
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {
                if (!populating) applyFromControls()
            }
        })
        cbTextKeyframe.setOnCheckedChangeListener { _, checked ->
            rowTextKf.visibility = if (checked) View.VISIBLE else View.GONE
            if (!populating) applyFromControls()
        }
        view.findViewById<Button>(R.id.btnSaveText).setOnClickListener { applyFromControls() }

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

    private fun selectedItem(): TextItem? {
        val texts = activity().projectManager.project.texts
        return if (selectedIndex in texts.indices) texts[selectedIndex] else null
    }

    private fun refreshList() {
        if (!::adapter.isInitialized) return
        adapter.items = activity().projectManager.project.texts.toList()
        adapter.notifyDataSetChanged()
    }

    private fun refreshEditor() {
        if (!::tvTextName.isInitialized) return
        val item = selectedItem()
        populating = true
        try {
            if (item == null) {
                tvTextName.setText(R.string.no_text_selected)
                etTextContent.setText("")
                etTextStart.setText("")
                etTextEnd.setText("")
                return
            }
            tvTextName.text = item.text.ifEmpty { "(teks kosong)" }
            etTextContent.setText(item.text)
            etTextStart.setText(fmt(item.start))
            etTextEnd.setText(fmt(item.end))
            spTextPos.setSelection(
                when (item.pos) { TextPos.BOTTOM -> 0; TextPos.CENTER -> 1; TextPos.TOP -> 2 }
            )
            sbTextSize.progress = (item.sizePct.toInt() - 3).coerceIn(0, 9)
            tvSizeLabel.text = getString(R.string.font_size) + ": ${item.sizePct.toInt()}%"
            val colorIdx = colors.indexOf(item.color).takeIf { it >= 0 } ?: 0
            spTextColor.setSelection(colorIdx)
            spTextAnim.setSelection(
                when (item.anim) {
                    com.dorry.videoeditor.model.TextAnim.FADE -> 1
                    com.dorry.videoeditor.model.TextAnim.SLIDE_UP -> 2
                    com.dorry.videoeditor.model.TextAnim.POP -> 3
                    com.dorry.videoeditor.model.TextAnim.TYPEWRITER -> 4
                    else -> 0
                }
            )
            val kf = item.keyframes
            cbTextKeyframe.isChecked = kf.enabled
            rowTextKf.visibility = if (kf.enabled) View.VISIBLE else View.GONE
            etKfX0.setText(fmt(kf.x0.toDouble()))
            etKfY0.setText(fmt(kf.y0.toDouble()))
            etKfX1.setText(fmt(kf.x1.toDouble()))
            etKfY1.setText(fmt(kf.y1.toDouble()))
            etKfO0.setText(((kf.o0 * 100).toInt()).toString())
            etKfO1.setText(((kf.o1 * 100).toInt()).toString())
        } finally {
            populating = false
        }
    }

    private fun applyFromControls() {
        val item = selectedItem() ?: return
        if (populating) return
        item.text = etTextContent.text.toString()
        item.start = parseD(etTextStart, item.start).coerceAtLeast(0.0)
        val end = parseD(etTextEnd, item.end)
        item.end = if (end > item.start) end else item.start + 0.1
        item.pos = when (spTextPos.selectedItemPosition) {
            1 -> TextPos.CENTER
            2 -> TextPos.TOP
            else -> TextPos.BOTTOM
        }
        item.sizePct = (sbTextSize.progress + 3).toFloat().coerceIn(3f, 12f)
        item.color = colors.getOrElse(spTextColor.selectedItemPosition) { Color.WHITE }
        item.anim = when (spTextAnim.selectedItemPosition) {
            1 -> com.dorry.videoeditor.model.TextAnim.FADE
            2 -> com.dorry.videoeditor.model.TextAnim.SLIDE_UP
            3 -> com.dorry.videoeditor.model.TextAnim.POP
            4 -> com.dorry.videoeditor.model.TextAnim.TYPEWRITER
            else -> com.dorry.videoeditor.model.TextAnim.NONE
        }
        val kf = item.keyframes
        kf.enabled = cbTextKeyframe.isChecked
        kf.x0 = parseF(etKfX0, kf.x0)
        kf.y0 = parseF(etKfY0, kf.y0)
        kf.x1 = parseF(etKfX1, kf.x1)
        kf.y1 = parseF(etKfY1, kf.y1)
        kf.o0 = (parseI(etKfO0, (kf.o0 * 100).toInt()) / 100f).coerceIn(0f, 1f)
        kf.o1 = (parseI(etKfO1, (kf.o1 * 100).toInt()) / 100f).coerceIn(0f, 1f)
        tvTextName.text = item.text.ifEmpty { "(teks kosong)" }
        refreshList()
        activity().onProjectChanged()
    }

    private fun deleteText(idx: Int) {
        val texts = activity().projectManager.project.texts
        if (idx !in texts.indices) return
        texts.removeAt(idx)
        if (selectedIndex >= texts.size) selectedIndex = texts.size - 1
        activity().onProjectChanged()
        refreshList()
        refreshEditor()
    }

    private fun parseD(et: EditText, def: Double): Double = et.text.toString().toDoubleOrNull() ?: def
    private fun parseF(et: EditText, def: Float): Float = et.text.toString().toFloatOrNull() ?: def
    private fun parseI(et: EditText, def: Int): Int = et.text.toString().toIntOrNull() ?: def
    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
}
