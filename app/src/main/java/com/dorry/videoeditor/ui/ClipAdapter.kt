package com.dorry.videoeditor.ui

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.dorry.videoeditor.R
import com.dorry.videoeditor.export.FilterGraph
import com.dorry.videoeditor.model.Clip
import java.io.File

/**
 * Adapter timeline horizontal di MainActivity.
 * Tiap item: thumbnail (diambil di thread latar, cache sederhana),
 * nama klip, durasi efektif. Item terpilih diberi background berbeda.
 */
class ClipAdapter(
    var clips: List<Clip>,
    val onSelect: (Int) -> Unit,
    val selectedIndex: Int
) : RecyclerView.Adapter<ClipAdapter.ViewHolder>() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val thumbCache = HashMap<String, Bitmap?>()

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivThumb: ImageView = view.findViewById(R.id.ivThumb)
        val tvName: TextView = view.findViewById(R.id.tvClipName)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_clip, parent, false)
        return ViewHolder(view)
    }

    override fun getItemCount(): Int = clips.size

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val clip = clips[position]
        holder.tvName.text = displayClipName(clip, position)
        // Lebar item proporsional durasi efektif: 26dp per detik, min 64dp.
        val eff = FilterGraph.clipEffDur(clip)
        val density = holder.itemView.resources.displayMetrics.density
        val wPx = maxOf((64 * density).toInt(), (eff * 26 * density).toInt())
        val lp = holder.itemView.layoutParams
        lp.width = wPx
        holder.itemView.layoutParams = lp
        holder.itemView.setBackgroundColor(
            if (position == selectedIndex) holder.itemView.resources.getColor(R.color.accent_soft, null)
            else Color.TRANSPARENT
        )
        holder.itemView.setOnClickListener { onSelect(position) }

        val cached = thumbCache[clip.fileName]
        if (cached != null) {
            holder.ivThumb.setImageBitmap(cached)
        } else {
            holder.ivThumb.setImageResource(android.R.drawable.ic_menu_gallery)
            holder.ivThumb.tag = clip.fileName
            Thread {
                val bmp = loadThumb(holder.itemView.context.filesDir, clip.fileName)
                thumbCache[clip.fileName] = bmp
                mainHandler.post {
                    if (holder.ivThumb.tag == clip.fileName && bmp != null) {
                        holder.ivThumb.setImageBitmap(bmp)
                    }
                }
            }.start()
        }
    }

    private fun loadThumb(filesDir: File, fileName: String): Bitmap? {
        if (fileName.isEmpty()) return null
        val file = File(File(filesDir, "media"), fileName)
        if (!file.exists()) return null
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            // Frame di detik ke-1 (atau frame pertama bila video lebih pendek).
            retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } catch (_: Exception) {
            null
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }
}
