package com.dorry.videoeditor.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.dorry.videoeditor.R
import com.dorry.videoeditor.model.MusicItem
import java.util.Locale

class AudioAdapter(
    var items: List<MusicItem>,
    val onEdit: (Int) -> Unit,
    val onDelete: (Int) -> Unit
) : RecyclerView.Adapter<AudioAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvItemName)
        val tvInfo: TextView = view.findViewById(R.id.tvItemInfo)
        val btnEdit: Button = view.findViewById(R.id.btnItemEdit)
        val btnDelete: Button = view.findViewById(R.id.btnItemDelete)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_audio, parent, false)
        return ViewHolder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.tvName.text = item.name.ifEmpty { item.fileName }
        val kind = if (item.kind == "voiceover") "Voiceover" else "Musik"
        holder.tvInfo.text = String.format(
            Locale.US, "%s - vol %d%% - fade %.1f/%.1f dtk",
            kind, item.volume, item.fadeIn, item.fadeOut
        )
        holder.btnEdit.setOnClickListener { onEdit(position) }
        holder.btnDelete.setOnClickListener { onDelete(position) }
    }
}
