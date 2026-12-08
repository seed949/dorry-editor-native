package com.dorry.videoeditor.ui

import android.media.MediaMetadataRetriever
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.dorry.videoeditor.R
import com.dorry.videoeditor.model.MusicItem
import java.io.File

/**
 * Adapter track audio di timeline MainActivity (v1.3.0: waveform).
 * Tiap item: nama + jenis di baris atas, bentuk gelombang audio
 * (WaveformView, decode offline MediaCodec) di bawahnya — pengguna
 * melihat beat & bisa potong mengikuti irama. Lebar item proporsional
 * durasi audio (26dp/detik, min 64dp), seperti klip video.
 */
class AudioTrackAdapter(
    var items: List<MusicItem>,
    private val mediaDir: File
) : RecyclerView.Adapter<AudioTrackAdapter.ViewHolder>() {

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvName: TextView = view.findViewById(R.id.tvTrackName)
        val tvKind: TextView = view.findViewById(R.id.tvTrackKind)
        val waveform: WaveformView = view.findViewById(R.id.waveform)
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
        val file = File(mediaDir, item.fileName)
        // Lebar proporsional durasi (metadata saja, murah).
        val durSec = audioDurationSec(file)
        val density = holder.itemView.resources.displayMetrics.density
        val wPx = if (durSec > 0) {
            maxOf((64 * density).toInt(), (durSec * 26 * density).toInt())
        } else {
            (120 * density).toInt()
        }
        val lp = holder.itemView.layoutParams
        lp.width = wPx
        holder.itemView.layoutParams = lp
        if (file.exists()) holder.waveform.setAudioFile(file)
        else holder.waveform.setPeaks(null)
    }

    private fun audioDurationSec(file: File): Double {
        if (!file.exists()) return 0.0
        return try {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                val ms = retriever.extractMetadata(
                    MediaMetadataRetriever.METADATA_KEY_DURATION
                )?.toLongOrNull() ?: 0L
                ms / 1000.0
            } finally {
                try { retriever.release() } catch (_: Exception) {}
            }
        } catch (_: Exception) {
            0.0
        }
    }
}
