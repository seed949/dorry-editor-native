package com.dorry.videoeditor.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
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
import com.dorry.videoeditor.model.ClipType
import com.dorry.videoeditor.model.Transition
import java.io.File

/**
 * Adapter timeline horizontal di MainActivity (gaya CapCut v1.2.0).
 *
 * - Tiap klip tampil sebagai FILMSTRIP: beberapa frame yang diambil
 *   merata sepanjang klip, disusun berdampingan — bukan satu thumbnail
 *   atau kotak warna polos. Frame tengah selalu termasuk.
 * - DI ANTARA dua klip ada KOTAK TRANSISI putih kecil (28dp): ketuk
 *   untuk memilih transisi Potong/Hitam/Dissolve/Geser. Simbol dan nama
 *   transisi aktif tampil di kotaknya.
 *
 * Posisi adapter: genap = klip (klip ke-pos/2), ganjil = transisi
 * (sambungan setelah klip ke-pos/2, memakai clips[pos/2].transition).
 */
class ClipAdapter(
    var clips: List<Clip>,
    val onSelect: (Int) -> Unit,
    val selectedIndex: Int,
    val onTransitionClick: (Int) -> Unit = {}
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val stripCache = HashMap<String, Bitmap?>()

    companion object {
        private const val TYPE_CLIP = 0
        private const val TYPE_TRANS = 1
    }

    class ClipViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val ivThumb: ImageView = view.findViewById(R.id.ivThumb)
        val tvName: TextView = view.findViewById(R.id.tvClipName)
    }

    class TransViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val tvSymbol: TextView = view.findViewById(R.id.tvTransSymbol)
        val tvName: TextView = view.findViewById(R.id.tvTransName)
    }

    override fun getItemCount(): Int = if (clips.isEmpty()) 0 else clips.size * 2 - 1

    override fun getItemViewType(position: Int): Int =
        if (position % 2 == 0) TYPE_CLIP else TYPE_TRANS

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_CLIP) {
            ClipViewHolder(inflater.inflate(R.layout.item_clip, parent, false))
        } else {
            TransViewHolder(inflater.inflate(R.layout.item_transition, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        if (holder is TransViewHolder) {
            // Sambungan setelah klip ke-(position/2).
            val junction = position / 2
            val tr = clips.getOrNull(junction)?.transition ?: Transition.CUT
            holder.tvSymbol.text = transitionSymbol(tr)
            holder.tvName.text = transitionShortName(holder.itemView.context, tr)
            holder.itemView.setOnClickListener { onTransitionClick(junction) }
            return
        }
        holder as ClipViewHolder
        val clipIndex = position / 2
        val clip = clips[clipIndex]
        holder.tvName.text = displayClipName(clip, clipIndex)
        // Lebar item proporsional durasi efektif: 26dp per detik, min 64dp.
        val eff = FilterGraph.clipEffDur(clip)
        val density = holder.itemView.resources.displayMetrics.density
        val wPx = maxOf((64 * density).toInt(), (eff * 26 * density).toInt())
        val lp = holder.itemView.layoutParams
        lp.width = wPx
        holder.itemView.layoutParams = lp
        holder.itemView.setBackgroundColor(
            if (clipIndex == selectedIndex) holder.itemView.resources.getColor(R.color.accent_soft, null)
            else Color.TRANSPARENT
        )
        holder.itemView.setOnClickListener { onSelect(clipIndex) }

        // Filmstrip: jumlah sel ~1 per 48dp lebar item (maks 12 sel).
        val cellW = (48 * density).toInt().coerceAtLeast(1)
        val cells = (wPx / cellW).coerceIn(1, 12)
        val cellH = (40 * density).toInt()
        val key = "${clip.fileName}|${clip.type}|${clip.start}|${clip.end}|" +
            "${clip.duration}|${clip.mediaDuration}|$cells|$wPx"
        val cached = stripCache[key]
        if (cached != null) {
            holder.ivThumb.setImageBitmap(cached)
        } else {
            holder.ivThumb.setImageResource(android.R.drawable.ic_menu_gallery)
            holder.ivThumb.tag = key
            Thread {
                val bmp = loadStrip(holder.itemView.context.filesDir, clip, cells, wPx, cellH)
                stripCache[key] = bmp
                mainHandler.post {
                    if (holder.ivThumb.tag == key && bmp != null) {
                        holder.ivThumb.setImageBitmap(bmp)
                    }
                }
            }.start()
        }
    }

    private fun transitionSymbol(tr: Transition): String = when (tr) {
        Transition.CUT -> "—"
        Transition.FADE -> "◐"
        Transition.DISSOLVE -> "◑"
        Transition.WIPE -> "→"
    }

    private fun transitionShortName(ctx: android.content.Context, tr: Transition): String = when (tr) {
        Transition.CUT -> ctx.getString(R.string.transition_cut)
        Transition.FADE -> ctx.getString(R.string.transition_fade)
        Transition.DISSOLVE -> ctx.getString(R.string.transition_dissolve)
        Transition.WIPE -> ctx.getString(R.string.transition_wipe)
    }

    /**
     * Susun filmstrip: ambil [cells] frame merata sepanjang klip (frame
     * tengah selalu termasuk), skala tiap frame ke ukuran sel, gambar
     * berdampingan dalam satu bitmap selebar item.
     */
    private fun loadStrip(
        filesDir: File, clip: Clip, cells: Int, stripW: Int, stripH: Int
    ): Bitmap? {
        if (clip.fileName.isEmpty()) return null
        val file = File(File(filesDir, "media"), clip.fileName)
        if (!file.exists()) return null
        val strip = Bitmap.createBitmap(stripW.coerceAtLeast(1), stripH.coerceAtLeast(1), Bitmap.Config.RGB_565)
        val canvas = Canvas(strip)
        val cellW = stripW / cells
        return try {
            if (clip.type == ClipType.IMAGE) {
                // Foto: satu gambar yang sama di semua sel.
                val bmp = decodeScaled(file, cellW, stripH) ?: return null
                for (i in 0 until cells) {
                    drawCell(canvas, bmp, i * cellW, 0, cellW, stripH)
                }
                bmp.recycle()
            } else {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(file.absolutePath)
                    val rawEnd = if (clip.end > 0) clip.end else clip.mediaDuration
                    val from = clip.start.coerceAtLeast(0.0)
                    val to = if (rawEnd > from) rawEnd else from + 0.1
                    for (i in 0 until cells) {
                        // Titik tengah tiap sel — sel tengah = frame tengah klip.
                        val frac = (i + 0.5) / cells
                        val tSec = from + frac * (to - from)
                        val frame = retriever.getFrameAtTime(
                            (tSec * 1_000_000).toLong(),
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                        ) ?: retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        if (frame != null) {
                            drawCell(canvas, frame, i * cellW, 0, cellW, stripH)
                            frame.recycle()
                        }
                    }
                } finally {
                    try { retriever.release() } catch (_: Exception) {}
                }
            }
            strip
        } catch (_: Exception) {
            null
        }
    }

    /** Gambar [src] mengisi sel (tengah-crop) tanpa mengubah rasio. */
    private fun drawCell(canvas: Canvas, src: Bitmap, left: Int, top: Int, w: Int, h: Int) {
        val srcW = src.width.toFloat()
        val srcH = src.height.toFloat()
        val scale = maxOf(w / srcW, h / srcH)
        val dw = (srcW * scale).toInt()
        val dh = (srcH * scale).toInt()
        val dx = left + (w - dw) / 2
        val dy = top + (h - dh) / 2
        val dst = Rect(dx, dy, dx + dw, dy + dh)
        canvas.drawBitmap(src, null, dst, null)
    }

    /** Decode gambar diperkecil mendekati ukuran target (hemat memori). */
    private fun decodeScaled(file: File, targetW: Int, targetH: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        var sample = 1
        while (opts.outWidth / sample > targetW * 2 || opts.outHeight / sample > targetH * 2) {
            sample *= 2
        }
        return BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sample }
        )
    }
}
