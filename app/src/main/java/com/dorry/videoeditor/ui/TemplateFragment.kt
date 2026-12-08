package com.dorry.videoeditor.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.dorry.videoeditor.R
import com.dorry.videoeditor.model.Templates

/**
 * Panel Template v1.3.0: 2 template sekali ketuk yang merangkai fitur
 * yang sudah ada jadi timeline siap edit (BUKAN video jadi):
 * - "Drama 60 detik": 6 slot klip 10 detik + subtitle drama per adegan.
 * - "Jedag-jedug": 8 slot potongan cepat mengikuti beat + speed ramp.
 * Slot kosong tinggal diganti klip asli lewat panel Potong
 * ("Ganti dengan Video/Foto") dan teks placeholder diedit di panel Teks.
 * Menerapkan template MENGGANTI proyek sekarang (konfirmasi dulu).
 */
class TemplateFragment : Fragment() {

    private fun activity(): MainActivity = requireActivity() as MainActivity

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_template, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.findViewById<Button>(R.id.btnTemplateDrama).setOnClickListener {
            confirmApply(Templates.DRAMA_60)
        }
        view.findViewById<Button>(R.id.btnTemplateJedag).setOnClickListener {
            confirmApply(Templates.JEDAG_JEDUG)
        }
    }

    private fun confirmApply(kind: String) {
        val project = activity().projectManager.project
        val name = if (kind == Templates.DRAMA_60) {
            getString(R.string.template_drama)
        } else {
            getString(R.string.template_jedag)
        }
        val empty = project.clips.isEmpty() && project.texts.isEmpty() &&
            project.overlays.isEmpty() && project.music.isEmpty()
        if (empty) {
            activity().applyTemplate(kind)
            return
        }
        AlertDialog.Builder(requireContext())
            .setTitle(name)
            .setMessage(getString(R.string.template_confirm))
            .setPositiveButton(R.string.template_apply) { _, _ ->
                activity().applyTemplate(kind)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }
}
