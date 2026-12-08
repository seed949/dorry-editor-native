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
import android.widget.Spinner
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.dorry.videoeditor.R
import com.dorry.videoeditor.model.Clip
import com.dorry.videoeditor.model.KenBurns
import com.dorry.videoeditor.model.Transition
import java.util.Locale

/** Panel Efek: transisi, reverse, freeze, Ken Burns, blur background. */
class EffectsFragment : Fragment() {

    private var populating = false

    private lateinit var tvNoClip: TextView
    private lateinit var layoutControls: LinearLayout
    private lateinit var tvEffectsName: TextView
    private lateinit var rowFreezeDur: LinearLayout
    private lateinit var etFreezeDur: EditText
    private lateinit var spTransition: Spinner
    private lateinit var spKenBurns: Spinner
    private lateinit var cbReverse: CheckBox
    private lateinit var cbFreeze: CheckBox
    private lateinit var cbBlurBg: CheckBox

    private fun activity(): MainActivity = requireActivity() as MainActivity

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_effects, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        tvNoClip = view.findViewById(R.id.tvNoClip)
        layoutControls = view.findViewById(R.id.layoutControls)
        tvEffectsName = view.findViewById(R.id.tvEffectsName)
        rowFreezeDur = view.findViewById(R.id.rowFreezeDur)
        etFreezeDur = view.findViewById(R.id.etFreezeDur)
        spTransition = view.findViewById(R.id.spTransition)
        spKenBurns = view.findViewById(R.id.spKenBurns)
        cbReverse = view.findViewById(R.id.cbReverse)
        cbFreeze = view.findViewById(R.id.cbFreeze)
        cbBlurBg = view.findViewById(R.id.cbBlurBg)

        spTransition.adapter = simpleAdapter(
            listOf(
                getString(R.string.transition_cut), getString(R.string.transition_fade),
                getString(R.string.transition_dissolve), getString(R.string.transition_wipe)
            )
        )
        spKenBurns.adapter = simpleAdapter(
            listOf(getString(R.string.kenburns_none), getString(R.string.kenburns_in), getString(R.string.kenburns_out))
        )

        spTransition.onItemSelectedListener = itemListener { applyFromControls() }
        spKenBurns.onItemSelectedListener = itemListener { applyFromControls() }
        cbReverse.setOnCheckedChangeListener { _, _ -> if (!populating) applyFromControls() }
        cbFreeze.setOnCheckedChangeListener { _, checked ->
            rowFreezeDur.visibility = if (checked) View.VISIBLE else View.GONE
            if (!populating) applyFromControls()
        }
        cbBlurBg.setOnCheckedChangeListener { _, _ -> if (!populating) applyFromControls() }
        view.findViewById<Button>(R.id.btnSaveEffects).setOnClickListener { applyFromControls() }

        refreshEditor()
    }

    override fun onResume() {
        super.onResume()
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

    private fun selectedClip(): Clip? {
        val clips = activity().projectManager.project.clips
        val i = activity().selectedClipIndex
        return if (i in clips.indices) clips[i] else null
    }

    private fun refreshEditor() {
        if (!::tvEffectsName.isInitialized) return
        val clip = selectedClip()
        populating = true
        try {
            if (clip == null) {
                tvNoClip.visibility = View.VISIBLE
                layoutControls.visibility = View.GONE
                return
            }
            tvNoClip.visibility = View.GONE
            layoutControls.visibility = View.VISIBLE
            tvEffectsName.text = clip.name.ifEmpty { clip.fileName }
            etFreezeDur.setText(fmt(clip.freezeDur))
            spTransition.setSelection(
                when (clip.transition) {
                    Transition.CUT -> 0; Transition.FADE -> 1
                    Transition.DISSOLVE -> 2; Transition.WIPE -> 3
                }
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

    private fun applyFromControls() {
        val clip = selectedClip() ?: return
        if (populating) return
        clip.transition = when (spTransition.selectedItemPosition) {
            1 -> Transition.FADE
            2 -> Transition.DISSOLVE
            3 -> Transition.WIPE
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
        activity().onProjectChanged()
    }

    private fun parseD(et: EditText, def: Double): Double =
        et.text.toString().toDoubleOrNull() ?: def

    private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
}
