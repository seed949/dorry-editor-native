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
import java.util.Locale

/** Panel Kecepatan: kecepatan klip terpilih 0,5x–2x. */
class SpeedFragment : Fragment() {

    private var populating = false

    private lateinit var tvNoClip: TextView
    private lateinit var layoutControls: LinearLayout
    private lateinit var tvSpeedName: TextView
    private lateinit var tvSpeedLabel: TextView
    private lateinit var sbSpeed: SeekBar

    private fun activity(): MainActivity = requireActivity() as MainActivity

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_speed, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        tvNoClip = view.findViewById(R.id.tvNoClip)
        layoutControls = view.findViewById(R.id.layoutControls)
        tvSpeedName = view.findViewById(R.id.tvSpeedName)
        tvSpeedLabel = view.findViewById(R.id.tvSpeedLabel)
        sbSpeed = view.findViewById(R.id.sbSpeed)

        sbSpeed.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                if (fromUser) {
                    tvSpeedLabel.text = getString(R.string.speed) + ": " +
                        String.format(Locale.US, "%.2fx", (p + 50) / 100.0)
                }
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {
                if (!populating) applyFromControls()
            }
        })
        view.findViewById<Button>(R.id.btnSaveSpeed).setOnClickListener { applyFromControls() }
        // Preset sekali ketuk v1.3.0 (ala CapCut: preset, bukan angka).
        view.findViewById<Button>(R.id.btnPresetNormal).setOnClickListener { applyPreset(1.0) }
        view.findViewById<Button>(R.id.btnPresetSlow).setOnClickListener { applyPreset(0.5) }
        view.findViewById<Button>(R.id.btnPresetFast).setOnClickListener { applyPreset(2.0) }
        view.findViewById<Button>(R.id.btnRampUp).setOnClickListener {
            activity().applySpeedRamp(listOf(0.5, 0.75, 1.25, 2.0))
            refreshEditor()
        }
        view.findViewById<Button>(R.id.btnRampDown).setOnClickListener {
            activity().applySpeedRamp(listOf(2.0, 1.25, 0.75, 0.5))
            refreshEditor()
        }

        refreshEditor()
    }

    override fun onResume() {
        super.onResume()
        refreshEditor()
    }

    private fun selectedClip(): Clip? {
        val clips = activity().projectManager.project.clips
        val i = activity().selectedClipIndex
        return if (i in clips.indices) clips[i] else null
    }

    private fun refreshEditor() {
        if (!::tvSpeedName.isInitialized) return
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
            tvSpeedName.text = clip.name.ifEmpty { clip.fileName }
            sbSpeed.progress = ((clip.speed * 100).toInt() - 50).coerceIn(0, 150)
            tvSpeedLabel.text = getString(R.string.speed) + ": " +
                String.format(Locale.US, "%.2fx", clip.speed)
        } finally {
            populating = false
        }
    }

    private fun applyFromControls() {
        val clip = selectedClip() ?: return
        if (populating) return
        clip.speed = ((sbSpeed.progress + 50) / 100.0).coerceIn(0.5, 2.0)
        activity().onProjectChanged()
    }

    /** Preset sekali ketuk: atur kecepatan klip terpilih + simpan. */
    private fun applyPreset(speed: Double) {
        val clip = selectedClip() ?: return
        clip.speed = speed
        sbSpeed.progress = ((speed * 100).toInt() - 50).coerceIn(0, 150)
        tvSpeedLabel.text = getString(R.string.speed) + ": " +
            String.format(Locale.US, "%.2fx", speed)
        activity().onProjectChanged()
    }
}
