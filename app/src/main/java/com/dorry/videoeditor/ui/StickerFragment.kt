package com.dorry.videoeditor.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.dorry.videoeditor.R
import com.dorry.videoeditor.model.ClipType
import com.dorry.videoeditor.model.OverlayItem

/**
 * Panel Stiker: tambah gambar sebagai overlay (stiker) + daftar stiker.
 * Stiker adalah gambar overlay di atas video — posisi & ukuran diatur
 * di panel Overlay.
 */
class StickerFragment : Fragment() {

    private lateinit var adapter: OverlayAdapter

    private fun activity(): MainActivity = requireActivity() as MainActivity

    private val pickImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@registerForActivityResult
        val pm = activity().projectManager
        val fileName = pm.importMedia(uri, "jpg")
        if (fileName == null) {
            Toast.makeText(requireContext(), R.string.toast_import_failed, Toast.LENGTH_SHORT).show()
            return@registerForActivityResult
        }
        val item = OverlayItem(
            type = ClipType.IMAGE, fileName = fileName, name = fileName,
            start = 0.0, end = 2.0, w = 25f
        )
        pm.project.overlays.add(item)
        activity().onProjectChanged()
        refreshList()
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View? = inflater.inflate(R.layout.fragment_sticker, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val rv = view.findViewById<RecyclerView>(R.id.rvStickers)
        rv.layoutManager = LinearLayoutManager(requireContext())
        adapter = OverlayAdapter(
            emptyList(),
            // Edit = pindah ke panel Overlay untuk atur posisi & ukuran.
            onEdit = { activity().showPanel(7) },
            onDelete = { idx -> deleteSticker(idx) }
        )
        rv.adapter = adapter

        view.findViewById<Button>(R.id.btnAddSticker).setOnClickListener {
            pickImage.launch("image/*")
        }

        refreshList()
    }

    override fun onResume() {
        super.onResume()
        refreshList()
    }

    private fun refreshList() {
        if (!::adapter.isInitialized) return
        adapter.items = activity().projectManager.project.overlays.toList()
        adapter.notifyDataSetChanged()
    }

    private fun deleteSticker(idx: Int) {
        val overlays = activity().projectManager.project.overlays
        if (idx !in overlays.indices) return
        overlays.removeAt(idx)
        activity().onProjectChanged()
        refreshList()
    }
}
