package com.dorry.videoeditor.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.dorry.videoeditor.R
import com.dorry.videoeditor.model.TextItem
import java.util.Locale

class TextAdapter(
    var items: List<TextItem>,
    val onEdit: (Int) -> Unit,
    val onDelete: (Int) -> Unit
) : RecyclerView.Adapter<TextAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvItemName)
        val tvInfo: TextView = view.findViewById(R.id.tvItemInfo)
        val btnEdit: Button = view.findViewById(R.id.btnItemEdit)
        val btnDelete: Button = view.findViewById(R.id.btnItemDelete)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_text, parent, false)
        return ViewHolder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.tvName.text = item.text.ifEmpty { "(teks kosong)" }
        holder.tvInfo.text = String.format(
            Locale.US, "%.1f - %.1f dtk - %s", item.start, item.end, item.pos.name
        )
        holder.btnEdit.setOnClickListener { onEdit(position) }
        holder.btnDelete.setOnClickListener { onDelete(position) }
    }
}
