package com.dorry.videoeditor.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.ProgressBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import com.dorry.videoeditor.R

class ExportFragment : Fragment() {

    private var populating = false
    private var exporting = false

    private lateinit var spRatio: Spinner
    private lateinit var spRes: Spinner
    private lateinit var tvWarn4k: TextView
    private lateinit var cbFade: CheckBox
    private lateinit var btnExport: Button
    private lateinit var btnCancelExport: Button
    private lateinit var btnSaveDownloads: Button
    private lateinit var btnPlayResult: Button
    private lateinit var pbExport: ProgressBar
    private lateinit var tvExportProgress: TextView
    private lateinit var tvExportStatus: TextView

    private val ratios = listOf("9:16", "16:9", "1:1", "4:5", "3:4")
    private val resolutions = listOf("720p", "1080p", "4K")

    private fun activity(): MainActivity = requireActivity() as MainActivity

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_export, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        spRatio = view.findViewById(R.id.spRatio)
        spRes = view.findViewById(R.id.spRes)
        tvWarn4k = view.findViewById(R.id.tvWarn4k)
        cbFade = view.findViewById(R.id.cbFade)
        btnExport = view.findViewById(R.id.btnExport)
        btnCancelExport = view.findViewById(R.id.btnCancelExport)
        btnSaveDownloads = view.findViewById(R.id.btnSaveDownloads)
        btnPlayResult = view.findViewById(R.id.btnPlayResult)
        pbExport = view.findViewById(R.id.pbExport)
        tvExportProgress = view.findViewById(R.id.tvExportProgress)
        tvExportStatus = view.findViewById(R.id.tvExportStatus)

        spRatio.adapter = simpleAdapter(ratios)
        spRes.adapter = simpleAdapter(resolutions)

        populating = true
        try {
            val project = activity().projectManager.project
            spRatio.setSelection(ratios.indexOf(project.ratio).takeIf { it >= 0 } ?: 0)
            spRes.setSelection(resolutions.indexOf(project.res).takeIf { it >= 0 } ?: 0)
            tvWarn4k.visibility = if (project.res == "4K") View.VISIBLE else View.GONE
            cbFade.isChecked = project.fadeEnabled
        } finally {
            populating = false
        }

        spRatio.onItemSelectedListener = itemListener {
            val project = activity().projectManager.project
            project.ratio = ratios.getOrElse(spRatio.selectedItemPosition) { "9:16" }
            activity().onProjectChanged()
        }
        spRes.onItemSelectedListener = itemListener {
            val project = activity().projectManager.project
            project.res = resolutions.getOrElse(spRes.selectedItemPosition) { "720p" }
            tvWarn4k.visibility = if (project.res == "4K") View.VISIBLE else View.GONE
            activity().onProjectChanged()
        }
        cbFade.setOnCheckedChangeListener { _, checked ->
            if (!populating) {
                activity().projectManager.project.fadeEnabled = checked
                activity().onProjectChanged()
            }
        }

        btnExport.setOnClickListener { startExport() }
        btnCancelExport.setOnClickListener {
            activity().exporter.cancel()
        }
        btnSaveDownloads.setOnClickListener {
            val file = activity().exporter.outputFile
            if (!file.exists()) {
                Toast.makeText(requireContext(), R.string.toast_no_export_file, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val uri = activity().exporter.saveToDownloads(file)
            if (uri != null) {
                Toast.makeText(requireContext(), R.string.toast_saved_download, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(requireContext(), R.string.toast_save_failed, Toast.LENGTH_SHORT).show()
            }
        }
        btnPlayResult.setOnClickListener {
            val file = activity().exporter.outputFile
            if (!file.exists()) {
                Toast.makeText(requireContext(), R.string.toast_no_export_file, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            activity().playExportedFile()
        }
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

    private fun startExport() {
        if (exporting) return
        val act = activity()
        val project = act.projectManager.project
        if (project.clips.isEmpty()) {
            Toast.makeText(requireContext(), R.string.empty_clips, Toast.LENGTH_SHORT).show()
            return
        }
        exporting = true
        btnExport.isEnabled = false
        btnCancelExport.visibility = View.VISIBLE
        btnSaveDownloads.visibility = View.GONE
        btnPlayResult.visibility = View.GONE
        pbExport.visibility = View.VISIBLE
        pbExport.progress = 0
        tvExportProgress.text = "0%"
        tvExportStatus.text = ""
        act.exporter.export(
            project,
            act.projectManager,
            onProgress = { pct ->
                pbExport.progress = pct
                tvExportProgress.text = "$pct%"
            },
            onDone = { success, _, error ->
                exporting = false
                btnExport.isEnabled = true
                btnCancelExport.visibility = View.GONE
                pbExport.visibility = View.GONE
                if (success) {
                    tvExportProgress.text = "100%"
                    tvExportStatus.setText(R.string.toast_export_done)
                    btnSaveDownloads.visibility = View.VISIBLE
                    btnPlayResult.visibility = View.VISIBLE
                    Toast.makeText(requireContext(), R.string.toast_export_done, Toast.LENGTH_SHORT).show()
                } else {
                    tvExportStatus.text = error ?: getString(R.string.toast_export_failed)
                    Toast.makeText(
                        requireContext(),
                        getString(R.string.toast_export_failed) + (error?.let { ": $it" } ?: ""),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        )
    }
}
