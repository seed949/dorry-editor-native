package com.dorry.videoeditor.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.dorry.videoeditor.R
import com.dorry.videoeditor.model.Clip

/** Panel Filter: kecerahan / kontras / saturasi / temperatur klip terpilih. */
class FilterFragment : Fragment() {

    private var populating = false

    private lateinit var tvNoClip: TextView
    private lateinit var layoutControls: LinearLayout
    private lateinit var tvFilterName: TextView
    private lateinit var sbBrightness: SeekBar
    private lateinit var sbContrast: SeekBar
    private lateinit var sbSaturation: SeekBar
    private lateinit var sbTemp: SeekBar
    private lateinit var tvBrightnessLabel: TextView
    private lateinit var tvContrastLabel: TextView
    private lateinit var tvSaturationLabel: TextView
    private lateinit var tvTempLabel: TextView

    private fun activity(): MainActivity = requireActivity() as MainActivity

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_filter, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        tvNoClip = view.findViewById(R.id.tvNoClip)
        layoutControls = view.findViewById(R.id.layoutControls)
        tvFilterName = view.findViewById(R.id.tvFilterName)
        sbBrightness = view.findViewById(R.id.sbBrightness)
        sbContrast = view.findViewById(R.id.sbContrast)
        sbSaturation = view.findViewById(R.id.sbSaturation)
        sbTemp = view.findViewById(R.id.sbTemp)
        tvBrightnessLabel = view.findViewById(R.id.tvBrightnessLabel)
        tvContrastLabel = view.findViewById(R.id.tvContrastLabel)
        tvSaturationLabel = view.findViewById(R.id.tvSaturationLabel)
        tvTempLabel = view.findViewById(R.id.tvTempLabel)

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
        view.findViewById<Button>(R.id.btnSaveFilter).setOnClickListener { applyFromControls() }

        refreshEditor()
    }

    override fun onResume() {
        super.onResume()
        refreshEditor()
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

    private fun selectedClip(): Clip? {
        val clips = activity().projectManager.project.clips
        val i = activity().selectedClipIndex
        return if (i in clips.indices) clips[i] else null
    }

    private fun refreshEditor() {
        if (!::tvFilterName.isInitialized) return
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
            tvFilterName.text = clip.name.ifEmpty { clip.fileName }
            sbBrightness.progress = ((clip.brightness * 100).toInt() + 100).coerceIn(0, 200)
            sbContrast.progress = (clip.contrast * 100).toInt().coerceIn(0, 200)
            sbSaturation.progress = (clip.saturation * 100).toInt().coerceIn(0, 200)
            sbTemp.progress = (clip.temperature + 100).coerceIn(0, 200)
            tvBrightnessLabel.text = getString(R.string.brightness) + ": ${(clip.brightness * 100).toInt()}"
            tvContrastLabel.text = getString(R.string.contrast) + ": ${(clip.contrast * 100).toInt()}%"
            tvSaturationLabel.text = getString(R.string.saturation) + ": ${(clip.saturation * 100).toInt()}%"
            tvTempLabel.text = getString(R.string.temperature) + ": ${clip.temperature}"
        } finally {
            populating = false
        }
    }

    private fun applyFromControls() {
        val clip = selectedClip() ?: return
        if (populating) return
        clip.brightness = (sbBrightness.progress - 100) / 100.0
        clip.contrast = sbContrast.progress / 100.0
        clip.saturation = sbSaturation.progress / 100.0
        clip.temperature = (sbTemp.progress - 100).coerceIn(-100, 100)
        activity().onProjectChanged()
    }
}
