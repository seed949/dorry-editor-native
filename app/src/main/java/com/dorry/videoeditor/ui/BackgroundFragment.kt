package com.dorry.videoeditor.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.dorry.videoeditor.R
import com.dorry.videoeditor.model.Clip

/**
 * Panel Latar: blur background klip terpilih + fade hitam awal/akhir proyek.
 */
class BackgroundFragment : Fragment() {

    private var populating = false

    private lateinit var tvNoClip: TextView
    private lateinit var cbBlurBgClip: CheckBox
    private lateinit var cbFadeBg: CheckBox

    private fun activity(): MainActivity = requireActivity() as MainActivity

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_background, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        tvNoClip = view.findViewById(R.id.tvNoClip)
        cbBlurBgClip = view.findViewById(R.id.cbBlurBgClip)
        cbFadeBg = view.findViewById(R.id.cbFadeBg)

        view.findViewById<Button>(R.id.btnSaveBackground).setOnClickListener { applyFromControls() }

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
        if (!::cbBlurBgClip.isInitialized) return
        val clip = selectedClip()
        populating = true
        try {
            tvNoClip.visibility = if (clip == null) View.VISIBLE else View.GONE
            cbBlurBgClip.isEnabled = clip != null
            cbBlurBgClip.isChecked = clip?.blurBg ?: false
            cbFadeBg.isChecked = activity().projectManager.project.fadeEnabled
        } finally {
            populating = false
        }
    }

    private fun applyFromControls() {
        if (populating) return
        val clip = selectedClip()
        if (clip != null) clip.blurBg = cbBlurBgClip.isChecked
        activity().projectManager.project.fadeEnabled = cbFadeBg.isChecked
        activity().onProjectChanged()
    }
}
