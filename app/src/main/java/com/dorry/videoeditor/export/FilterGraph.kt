package com.dorry.videoeditor.export

import com.dorry.videoeditor.model.Clip
import com.dorry.videoeditor.model.ClipType
import com.dorry.videoeditor.model.KenBurns
import com.dorry.videoeditor.model.Project
import com.dorry.videoeditor.model.TextAnim
import com.dorry.videoeditor.model.TextItem
import com.dorry.videoeditor.model.TextPos
import com.dorry.videoeditor.model.Transition
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// Port setia graph.js Dorry Editor web (sudah tervalidasi render sungguhan
// dengan ffmpeg sistem). Semua label filter, urutan input, dan perilaku
// tepi dipertahankan supaya hasil export native identik dengan versi web.
// Teks/overlay masuk sebagai PNG (bukan drawtext) — aman dari karakter
// '%' / '\'' pada teks pengguna.
// ---------------------------------------------------------------------------

data class TextPng(val path: String, val w: Int, val h: Int)

data class GraphResult(
    val filter: String,
    val vOut: String,
    val aOut: String?,
    val totalDur: Double,
    val dims: Pair<Int, Int>,
    val starts: List<Double>
)

object FilterGraph {

    private val DIMS = mapOf(
        "9:16" to mapOf("720p" to (720 to 1280), "1080p" to (1080 to 1920), "4K" to (2160 to 3840)),
        "16:9" to mapOf("720p" to (1280 to 720), "1080p" to (1920 to 1080), "4K" to (3840 to 2160)),
        "1:1" to mapOf("720p" to (720 to 720), "1080p" to (1080 to 1080), "4K" to (2160 to 2160)),
        "4:5" to mapOf("720p" to (864 to 1080), "1080p" to (1080 to 1350), "4K" to (2160 to 2700)),
        "3:4" to mapOf("720p" to (810 to 1080), "1080p" to (1080 to 1440), "4K" to (2160 to 2880))
    )

    fun targetDims(ratio: String, res: String): Pair<Int, Int> {
        val r = DIMS[ratio] ?: DIMS["9:16"]!!
        return r[res] ?: r["1080p"]!!
    }

    private fun f2(v: Double): String = String.format(Locale.US, "%.2f", v)
    private fun f3(v: Double): String = String.format(Locale.US, "%.3f", v)

    /** Durasi efektif klip setelah trim + kecepatan (sama seperti graph.js). */
    fun clipEffDur(clip: Clip): Double {
        if (clip.freeze) return clip.freezeDur
        var raw: Double = if (clip.type == ClipType.IMAGE) {
            clip.duration
        } else {
            val end = if (clip.end > 0) clip.end else clip.mediaDuration
            end - clip.start
        }
        if (raw <= 0) raw = 0.1
        val sp = if (clip.speed == 0.0) 1.0 else clip.speed
        return raw / sp
    }

    /** Waktu mulai tiap klip di timeline (transisi xfade "memakan" 0.5 dtk overlap). */
    fun clipStartTimes(project: Project): List<Double> {
        val starts = mutableListOf<Double>()
        var t = 0.0
        project.clips.forEachIndexed { i, c ->
            starts.add(t)
            if (i < project.clips.size - 1) {
                val tr = c.transition
                t += clipEffDur(c) - (if (isXfade(tr)) 0.5 else 0.0)
            }
        }
        return starts
    }

    /** Transisi yang digabung dengan xfade (overlap 0.5 dtk), bukan concat. */
    fun isXfade(tr: Transition): Boolean = tr == Transition.DISSOLVE || tr == Transition.WIPE

    fun totalDuration(project: Project): Double {
        if (project.clips.isEmpty()) return 0.0
        val starts = clipStartTimes(project)
        return starts.last() + clipEffDur(project.clips.last())
    }

    /** Interpolasi linear antar dua titik waktu, sebagai ekspresi ffmpeg. */
    fun lerpExpr(t0: Double, t1: Double, v0: Double, v1: Double, tv: String = "t"): String {
        val a = f3(t0); val b = f3(t1)
        val c = f2(v0); val d = f2(v1)
        if (t1 <= t0) return d
        return "if(lt($tv,$a),$c,if(gt($tv,$b),$d,$c+($d-$c)*($tv-$a)/${f3(t1 - t0)}))"
    }

    private fun clampNum(v: Double, lo: Double, hi: Double): Double = max(lo, min(hi, v))

    fun posToPx(pos: TextPos, w: Int, h: Int, tw: Int, th: Int): Pair<Int, Int> {
        val margin = (h * 0.06).roundToInt()
        return when (pos) {
            TextPos.TOP -> Pair((w - tw) / 2, margin)
            TextPos.CENTER -> Pair((w - tw) / 2, (h - th) / 2)
            else -> Pair((w - tw) / 2, h - th - margin)
        }
    }

    // ---- Argumen input ffmpeg (-ss/-t sebelum -i) ----

    fun inputArgsForClip(clip: Clip, path: String): List<String> {
        val a = mutableListOf<String>()
        when {
            clip.type == ClipType.IMAGE -> {
                if (clip.kenburns != KenBurns.NONE) {
                    // Ken Burns: zoompan butuh SATU frame input. Jangan -loop.
                    a.add("-i"); a.add(path)
                    return a
                }
                a.add("-loop"); a.add("1")
                a.add("-framerate"); a.add("30")
                a.add("-t"); a.add(f2(clipEffDur(clip)))
            }
            clip.freeze -> {
                a.add("-ss"); a.add(f2(clip.start))
                a.add("-t"); a.add("0.04")
            }
            else -> {
                a.add("-ss"); a.add(f2(clip.start))
                val end = if (clip.end > 0) clip.end else clip.mediaDuration
                a.add("-t"); a.add(f2(max(0.1, end - clip.start)))
            }
        }
        a.add("-i"); a.add(path)
        return a
    }

    fun inputArgsForOverlay(ov: com.dorry.videoeditor.model.OverlayItem, path: String): List<String> {
        val a = mutableListOf<String>()
        if (ov.type == ClipType.IMAGE) {
            a.add("-loop"); a.add("1")
            a.add("-framerate"); a.add("30")
            a.add("-t"); a.add(f2(max(0.1, ov.end - ov.start)))
        } else {
            a.add("-ss"); a.add(f2(ov.start))
            a.add("-t"); a.add(f2(max(0.1, ov.end - ov.start)))
        }
        a.add("-i"); a.add(path)
        return a
    }

    fun inputArgsForText(pngPath: String): List<String> =
        listOf("-loop", "1", "-framerate", "30", "-t", "30", "-i", pngPath)

    fun inputArgsForMusic(path: String): List<String> = listOf("-i", path)

    // ---- Pembangun filter graph ----

    /**
     * @param clipPaths path file klip (urutan = urutan timeline)
     * @param overlayPaths path file overlay (urutan = project.overlays)
     * @param textPngs PNG teks hasil render, per item teks: 1 PNG biasa,
     *   atau beberapa PNG prefix untuk animasi Ketik (v1.3.0)
     * @param musicPaths path file musik + voiceover (urutan = project.music)
     * @param hasAudio map index klip -> punya trek audio
     * @param noAudio true = bangun graph tanpa jalur audio sama sekali (fallback)
     */
    fun buildGraph(
        project: Project,
        clipPaths: List<String>,
        overlayPaths: List<String>,
        textPngs: List<List<TextPng>>,
        musicPaths: List<String>,
        hasAudio: Map<Int, Boolean>,
        noAudio: Boolean = false
    ): GraphResult {
        val (w, h) = targetDims(project.ratio, project.res)
        val parts = mutableListOf<String>()
        val n = project.clips.size
        val totalDur = totalDuration(project)
        val starts = clipStartTimes(project)

        // ---- 1. Rantai video tiap klip -> [v0..vN-1] ----
        project.clips.forEachIndexed { i, clip ->
            val eff = clipEffDur(clip)
            val chain = mutableListOf<String>()
            val label = "v$i"

            if (clip.freeze) {
                // Input sudah dipotong 0.04 dtk di -t; ulangi 1 frame itu.
                chain.add(
                    "trim=start=0:end=0.04,setpts=N/30/TB,loop=loop=-1:size=1:start=0," +
                        "trim=end=${f2(eff)},setpts=N/30/TB"
                )
            } else if (clip.type == ClipType.IMAGE && clip.kenburns != KenBurns.NONE) {
                val frames = max(15, (eff * clip.speed * 30).roundToInt())
                val z = if (clip.kenburns == KenBurns.ZOOM_OUT)
                    "if(eq(on\\,0)\\,1.5\\,max(zoom-0.0015\\,1.0))"
                else
                    "min(zoom+0.0015\\,1.5)"
                chain.add(
                    "zoompan=z='$z':x='iw/2-(iw/zoom/2)':y='ih/2-(ih/zoom/2)':" +
                        "d=$frames:s=${w}x$h:fps=30"
                )
                chain.add("setpts=(PTS-STARTPTS)/${f2(clip.speed)}")
            } else {
                chain.add("setpts=(PTS-STARTPTS)/${f2(clip.speed)}")
            }

            if (clip.reverse && clip.type == ClipType.VIDEO) chain.add("reverse")

            val b = clip.brightness; val c = clip.contrast; val s = clip.saturation
            if (b != 0.0 || c != 1.0 || s != 1.0) {
                chain.add("eq=brightness=${f2(b)}:contrast=${f2(c)}:saturation=${f2(s)}")
            }
            val temp = clip.temperature
            if (temp != 0) {
                val rs = String.format(Locale.US, "%.3f", temp / 100.0 * 0.35)
                val bs = String.format(Locale.US, "%.3f", -temp / 100.0 * 0.35)
                chain.add("colorbalance=rs=$rs:bs=$bs")
            }

            if (clip.blurBg) {
                parts.add("[$i:v]" + chain.joinToString(",") + ",split[bg$i][fg$i]")
                parts.add(
                    "[bg$i]scale=$w:$h:force_original_aspect_ratio=increase:flags=lanczos," +
                        "crop=$w:$h,boxblur=20:5,setsar=1[bgf$i]"
                )
                parts.add(
                    "[fg$i]scale=$w:$h:force_original_aspect_ratio=decrease:flags=lanczos," +
                        "setsar=1[fgf$i]"
                )
                parts.add("[bgf$i][fgf$i]overlay=(W-w)/2:(H-h)/2[tmp$i]")
                parts.add("[tmp$i]" + fadeAndFormat(i, clip, eff, project) + "[$label]")
                return@forEachIndexed
            }
            chain.add(
                "scale=$w:$h:force_original_aspect_ratio=decrease:flags=lanczos," +
                    "pad=$w:$h:(ow-iw)/2:(oh-ih)/2:color=black,setsar=1"
            )
            chain.add(fadeAndFormat(i, clip, eff, project))
            parts.add("[$i:v]" + chain.joinToString(",") + "[$label]")
        }

        // ---- 2. Gabung video: concat untuk cut/fade, xfade untuk dissolve/wipe ----
        var cur = "v0"
        var acc = clipEffDur(project.clips[0])
        for (j in 1 until n) {
            val tr = project.clips[j - 1].transition
            val effJ = clipEffDur(project.clips[j])
            if (tr == Transition.DISSOLVE) {
                val off = max(0.0, acc - 0.5)
                parts.add("[$cur][v$j]xfade=transition=fade:duration=0.5:offset=${f2(off)}[vx$j]")
                cur = "vx$j"
                acc = acc + effJ - 0.5
            } else if (tr == Transition.WIPE) {
                val off = max(0.0, acc - 0.5)
                parts.add("[$cur][v$j]xfade=transition=wipeleft:duration=0.5:offset=${f2(off)}[vx$j]")
                cur = "vx$j"
                acc = acc + effJ - 0.5
            } else {
                parts.add("[$cur][v$j]concat=n=2:v=1:a=0[vc$j]")
                cur = "vc$j"
                acc += effJ
            }
        }

        // ---- 3. Teks (PNG) di atas video ----
        // textPngs[k] = daftar PNG untuk teks ke-k: 1 PNG biasa, atau
        // beberapa PNG prefix untuk animasi Ketik (tiap prefix tampil di
        // satu segmen waktu yang sama panjang di dalam [start, end]).
        var textInputIdx = n + overlayPaths.size
        project.texts.forEachIndexed { k, tx ->
            val pngs = textPngs.getOrElse(k) { emptyList() }
            if (pngs.isEmpty()) return@forEachIndexed
            val kf = tx.keyframes
            val segDur = (tx.end - tx.start) / pngs.size
            pngs.forEachIndexed { j, png ->
                val idx = textInputIdx++
                val stream = "t${k}_$j"
                val (px, py) = posToPx(tx.pos, w, h, png.w, png.h)
                val segStart = tx.start + j * segDur
                val segEnd = if (j == pngs.size - 1) tx.end else tx.start + (j + 1) * segDur
                var xExpr: String
                var yExpr: String
                var opExpr: String? = null
                if (kf.enabled) {
                    xExpr = lerpExpr(tx.start, tx.end, kf.x0 / 100.0 * w, kf.x1 / 100.0 * w)
                    yExpr = lerpExpr(tx.start, tx.end, kf.y0 / 100.0 * h, kf.y1 / 100.0 * h)
                    opExpr = lerpExpr(tx.start, tx.end, kf.o0.toDouble(), kf.o1.toDouble(), "T")
                } else {
                    xExpr = px.toString()
                    yExpr = py.toString()
                }
                // Animasi teks preset v1.3.0 (lihat TextAnim):
                // - FADE: opacity naik 0->1 di awal & turun 1->0 di akhir
                //   (dikalikan keyframe opacity kalau keyframe aktif).
                // - SLIDE_UP: y bergeser dari +80px ke posisi akhir dalam
                //   0,5 dtk pertama; dilewati kalau keyframe aktif (keyframe
                //   sudah mengatur y).
                // - POP: skala PNG 0,5x -> 1x di 0,4 dtk pertama
                //   (scale eval=frame; 't' di sini = waktu stream yang
                //   sejajar dengan waktu timeline saat teks tampil).
                // - TYPEWRITER: ditangani lewat PNG prefix (di atas).
                var scaleFilter: String? = null
                when (tx.anim) {
                    TextAnim.FADE -> {
                        val fd = minOf(0.5, (tx.end - tx.start) / 2.0).coerceAtLeast(0.05)
                        val fade = "if(lt(T,${f2(tx.start + fd)}),(T-${f2(tx.start)})/${f2(fd)}," +
                            "if(gt(T,${f2(tx.end - fd)}),(${f2(tx.end)}-T)/${f2(fd)},1))"
                        opExpr = if (opExpr != null) "($opExpr)*($fade)" else fade
                    }
                    TextAnim.SLIDE_UP -> {
                        if (!kf.enabled) {
                            yExpr = lerpExpr(tx.start, tx.start + 0.5, py.toDouble() + 80.0, py.toDouble())
                        }
                    }
                    TextAnim.POP -> {
                        scaleFilter = "scale=w='iw*${lerpExpr(tx.start, tx.start + 0.4, 0.5, 1.0)}':h=-1:eval=frame"
                    }
                    else -> {}
                }
                val textChain = mutableListOf<String>()
                textChain.add("format=rgba")
                if (scaleFilter != null) textChain.add(scaleFilter)
                if (opExpr != null) {
                    // Opacity animasi pakai geq (colorchannelmixer menolak ekspresi ber-waktu).
                    textChain.add(
                        "geq=r='r(X,Y)':g='g(X,Y)':b='b(X,Y)':a='($opExpr)*255'"
                    )
                }
                parts.add("[$idx:v]" + textChain.joinToString(",") + "[$stream]")
                val out = "txt${k}_$j"
                parts.add(
                    "[$cur][$stream]overlay=x='$xExpr':y='$yExpr':" +
                        "enable='between(t,${f2(segStart)},${f2(segEnd)})':eof_action=pass[$out]"
                )
                cur = out
            }
        }

        // ---- 4. Overlay / PiP (gambar/video) ----
        project.overlays.forEachIndexed { k, ov ->
            val idx = n + k
            val stream = "o$k"
            val chain = mutableListOf<String>()
            val kf = ov.keyframes
            if (ov.chroma.enabled) {
                chain.add(
                    "chromakey=${ov.chroma.color}:${f2(ov.chroma.similarity)}:${f2(ov.chroma.blend)}"
                )
            }
            if (kf.enabled && (kf.scale0 != 1f || kf.scale1 != 1f)) {
                chain.add(
                    "scale=w='${lerpExpr(
                        ov.start, ov.end,
                        (w * ov.w / 100.0 * kf.scale0).roundToInt().toDouble(),
                        (w * ov.w / 100.0 * kf.scale1).roundToInt().toDouble()
                    )}':h=-1:flags=lanczos:eval=frame"
                )
            } else {
                chain.add("scale=${(w * ov.w / 100.0).roundToInt()}:-1:flags=lanczos")
            }
            if (kf.enabled && (kf.rot0 != 0f || kf.rot1 != 0f)) {
                chain.add(
                    "rotate=a='${lerpExpr(
                        ov.start, ov.end,
                        kf.rot0 * Math.PI / 180.0, kf.rot1 * Math.PI / 180.0
                    )}':fillcolor=none"
                )
            }
            val op = ov.opacity
            if (kf.enabled) {
                val opExpr2 = lerpExpr(ov.start, ov.end, kf.o0.toDouble(), kf.o1.toDouble(), "T")
                chain.add(
                    "format=rgba,geq=r='r(X,Y)':g='g(X,Y)':b='b(X,Y)':a='($opExpr2)*255'"
                )
            } else if (op != 1f) {
                chain.add("format=rgba,colorchannelmixer=aa='${f2(op.toDouble())}'")
            } else {
                chain.add("format=rgba")
            }
            parts.add("[$idx:v]" + chain.joinToString(",") + "[$stream]")
            val xExpr: String
            val yExpr: String
            if (kf.enabled) {
                xExpr = lerpExpr(ov.start, ov.end, kf.x0 / 100.0 * w, kf.x1 / 100.0 * w)
                yExpr = lerpExpr(ov.start, ov.end, kf.y0 / 100.0 * h, kf.y1 / 100.0 * h)
            } else {
                xExpr = (w * ov.x / 100.0).roundToInt().toString()
                yExpr = (h * ov.y / 100.0).roundToInt().toString()
            }
            val out = "ovx$k"
            parts.add(
                "[$cur][$stream]overlay=x='$xExpr':y='$yExpr':" +
                    "enable='between(t,${f2(ov.start)},${f2(ov.end)})':eof_action=pass[$out]"
            )
            cur = out
        }

        // ---- 5. Fade global video ----
        if (project.fadeEnabled && totalDur > 1.2) {
            val fo = max(0.0, totalDur - 0.5)
            parts.add("[$cur]fade=t=in:st=0:d=0.5,fade=t=out:st=${f2(fo)}:d=0.5[fv]")
            cur = "fv"
        }

        // ---- 6. Audio klip -> [ca] (dilewati kalau noAudio) ----
        var aOut: String? = null
        val audioParts = mutableListOf<String>()
        if (!noAudio) {
            project.clips.forEachIndexed { i, clip ->
                val eff = clipEffDur(clip)
                if (clip.type == ClipType.VIDEO && hasAudio[i] == true) {
                    val vol = clampNum(clip.volume / 100.0, 0.0, 1.5)
                    val ach = if (clip.freeze) {
                        listOf(
                            "volume=${f2(vol)}", "aresample=48000",
                            "aformat=sample_fmts=fltp:channel_layouts=stereo"
                        )
                    } else {
                        listOf(
                            "atempo=${f2(clip.speed)}", "volume=${f2(vol)}",
                            "aresample=48000", "aformat=sample_fmts=fltp:channel_layouts=stereo"
                        )
                    }
                    audioParts.add("[$i:a]" + ach.joinToString(",") + "[a$i]")
                } else {
                    // Klip tanpa audio (foto / video bisu) -> isi dengan sunyi.
                    audioParts.add(
                        "anullsrc=r=48000:cl=stereo,atrim=0:${f2(eff)}," +
                            "asetpts=PTS-STARTPTS[a$i]"
                    )
                }
            }
            val audioLabels = project.clips.indices.joinToString("") { "[a$it]" }
            if (n > 1) audioParts.add("${audioLabels}concat=n=$n:v=0:a=1[ca]")
            else audioParts.add("[a0]anull[ca]")
            aOut = "ca"

            // ---- 7. Musik + voiceover dicampur dengan audio klip ----
            val music = project.music
            val audioBase = n + overlayPaths.size + textPngs.sumOf { it.size }
            val mixInputs = mutableListOf<String>()
            if (music.isNotEmpty()) {
                music.forEachIndexed { k, m ->
                    val idx = audioBase + k
                    val fi = m.fadeIn; val fo2 = m.fadeOut
                    val mch = mutableListOf(
                        "atrim=0:${f2(totalDur)}", "asetpts=PTS-STARTPTS",
                        "volume=${f2(clampNum(m.volume / 100.0, 0.0, 1.5))}"
                    )
                    if (fi > 0) mch.add("afade=t=in:st=0:d=${f2(fi)}")
                    if (fo2 > 0) mch.add("afade=t=out:st=${f2(max(0.0, totalDur - fo2))}:d=${f2(fo2)}")
                    mch.add("aresample=48000")
                    mch.add("aformat=sample_fmts=fltp:channel_layouts=stereo")
                    audioParts.add("[$idx:a]" + mch.joinToString(",") + "[m$k]")
                    mixInputs.add("[m$k]")
                }
                if (mixInputs.isNotEmpty()) {
                    val all = "[ca]" + mixInputs.joinToString("")
                    audioParts.add(
                        "${all}amix=inputs=${1 + mixInputs.size}:" +
                            "duration=first:dropout_transition=0:normalize=0[amix]"
                    )
                    aOut = "amix"
                }
            }
            // Potong audio akhir tepat sepanjang video, lalu fade audio global.
            if (aOut != null) {
                audioParts.add("[$aOut]atrim=0:${f2(totalDur)},asetpts=PTS-STARTPTS[fa0]")
                aOut = "fa0"
            }
            if (aOut != null && project.fadeEnabled && totalDur > 1.2) {
                val afo = max(0.0, totalDur - 0.5)
                audioParts.add(
                    "[$aOut]afade=t=in:st=0:d=0.5,afade=t=out:st=${f2(afo)}:d=0.5[fa]"
                )
                aOut = "fa"
            }
        }

        val filter = (parts + audioParts).joinToString(";")
        return GraphResult(filter, cur, aOut, totalDur, w to h, starts)
    }

    private fun fadeAndFormat(i: Int, clip: Clip, eff: Double, project: Project): String {
        val f = mutableListOf<String>()
        if (i > 0 && project.clips[i - 1].transition == Transition.FADE) {
            f.add("fade=t=in:st=0:d=0.5")
        }
        if (i < project.clips.size - 1 && clip.transition == Transition.FADE && eff > 0.6) {
            f.add("fade=t=out:st=${f2(eff - 0.5)}:d=0.5")
        }
        f.add("fps=30,format=yuv420p")
        return f.joinToString(",")
    }

    /** Argumen output (setelah -filter_complex). libx264 butuh paket -gpl. */
    fun outputArgs(project: Project, vOut: String, aOut: String?, outPath: String): List<String> {
        val args = mutableListOf(
            "-filter_complex", "__FILTER__",
            "-map", "[$vOut]"
        )
        if (aOut != null) args.addAll(listOf("-map", "[$aOut]"))
        args.addAll(
            listOf(
                "-c:v", "libx264",
                "-preset", if (project.res == "4K") "ultrafast" else "veryfast",
                "-crf", if (project.res == "4K") "22" else "18",
                "-pix_fmt", "yuv420p"
            )
        )
        if (aOut != null) args.addAll(listOf("-c:a", "aac", "-b:a", "160k"))
        args.addAll(listOf("-movflags", "+faststart", "-y", outPath))
        return args
    }
}
