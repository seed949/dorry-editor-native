package com.dorry.videoeditor.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.dorry.videoeditor.R
import com.dorry.videoeditor.model.MusicItem

/**
 * Adapter track audio di timeline MainActivity.
 * Tiap item: blok lebar tetap 120dp berisi nama + jenis (Musik/Voiceover).
 * MusicItem tidak punya durasi, jadi lebar tidak proporsional.
 */
class AudioTrackAdapter(
    var items: List<MusicItem>
) : RecyclerView.Adapter<AudioTrackAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvTrackName)
        val tvKind: TextView = view.findViewById(R.id.tvTrackKind)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_audio_track, parent, false)
        return ViewHolder(view)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.tvName.text = item.name.ifEmpty { item.fileName }
        holder.tvKind.text = if (item.kind == "voiceover") {
            holder.itemView.context.getString(R.string.kind_voiceover)
        } else {
            holder.itemView.context.getString(R.string.kind_music)
        }
    }
}
