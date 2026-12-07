package com.dorry.videoeditor.ui

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.fragment.app.Fragment
import com.dorry.videoeditor.R

/** Panel Rasio: pilih rasio proyek, dipakai saat export. */
class RatioFragment : Fragment() {

    private lateinit var ratioButtons: List<Button>
    private val ratios = listOf("9:16", "16:9", "1:1", "4:5", "3:4")

    private fun activity(): MainActivity = requireActivity() as MainActivity

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_ratio, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        ratioButtons = listOf(
            view.findViewById(R.id.btnRatio916),
            view.findViewById(R.id.btnRatio169),
            view.findViewById(R.id.btnRatio11),
            view.findViewById(R.id.btnRatio45),
            view.findViewById(R.id.btnRatio34)
        )
        ratioButtons.forEachIndexed { i, b ->
            b.setOnClickListener {
                activity().projectManager.project.ratio = ratios[i]
                activity().onProjectChanged()
                refreshButtons()
            }
        }
        refreshButtons()
    }

    override fun onResume() {
        super.onResume()
        refreshButtons()
    }

    private fun refreshButtons() {
        if (!::ratioButtons.isInitialized) return
        val current = activity().projectManager.project.ratio
        val accent = requireContext().getColor(R.color.accent)
        ratioButtons.forEachIndexed { i, b ->
            val active = ratios[i] == current
            b.setBackgroundColor(if (active) accent else Color.TRANSPARENT)
            b.setTextColor(
                requireContext().getColor(if (active) R.color.text else R.color.muted)
            )
        }
    }
}
