package com.dorry.videoeditor.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

// ---------------------------------------------------------------------------
// Model proyek Dorry Editor (native). Struktur ini meniru spesifikasi
// Dorry Editor web (lihat ~/workspace/video-editor-apk/editor/NOTES.md):
// klip (video/foto), teks/subtitle drama, overlay/PiP, trek audio,
// rasio, resolusi, fade global. Semua angka mengikuti graph.js supaya
// hasil export ffmpeg identik dengan versi web.
// ---------------------------------------------------------------------------

enum class ClipType { VIDEO, IMAGE }
enum class Transition { CUT, FADE, DISSOLVE, WIPE }
enum class KenBurns { NONE, ZOOM_IN, ZOOM_OUT }
enum class TextPos { BOTTOM, TOP, CENTER }
// Animasi teks preset v1.3.0 (sekali ketuk, dibangun dari keyframe yang
// sudah ada): FADE = muncul/hilang halus, SLIDE_UP = geser dari bawah,
// POP = membesar, TYPEWRITER = muncul per huruf (render prefix PNG).
enum class TextAnim { NONE, FADE, SLIDE_UP, POP, TYPEWRITER }

data class Keyframes(
    var enabled: Boolean = false,
    // Posisi dalam % canvas (0-100). x/y = sudut kiri-atas PNG overlay.
    var x0: Float = 50f, var y0: Float = 80f,
    var x1: Float = 50f, var y1: Float = 80f,
    // Opacity 0..1
    var o0: Float = 1f, var o1: Float = 1f,
    // Khusus overlay: skala (pengali) dan rotasi (derajat)
    var scale0: Float = 1f, var scale1: Float = 1f,
    var rot0: Float = 0f, var rot1: Float = 0f
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("enabled", enabled)
        put("x0", x0.toDouble()); put("y0", y0.toDouble())
        put("x1", x1.toDouble()); put("y1", y1.toDouble())
        put("o0", o0.toDouble()); put("o1", o1.toDouble())
        put("scale0", scale0.toDouble()); put("scale1", scale1.toDouble())
        put("rot0", rot0.toDouble()); put("rot1", rot1.toDouble())
    }

    companion object {
        fun fromJson(o: JSONObject?): Keyframes {
            if (o == null) return Keyframes()
            return Keyframes(
                enabled = o.optBoolean("enabled", false),
                x0 = o.optDouble("x0", 50.0).toFloat(),
                y0 = o.optDouble("y0", 80.0).toFloat(),
                x1 = o.optDouble("x1", 50.0).toFloat(),
                y1 = o.optDouble("y1", 80.0).toFloat(),
                o0 = o.optDouble("o0", 1.0).toFloat(),
                o1 = o.optDouble("o1", 1.0).toFloat(),
                scale0 = o.optDouble("scale0", 1.0).toFloat(),
                scale1 = o.optDouble("scale1", 1.0).toFloat(),
                rot0 = o.optDouble("rot0", 0.0).toFloat(),
                rot1 = o.optDouble("rot1", 0.0).toFloat()
            )
        }
    }
}

data class Clip(
    var id: String = UUID.randomUUID().toString(),
    var type: ClipType = ClipType.VIDEO,
    // Nama file di filesDir/media (disalin saat import, supaya autosave awet)
    var fileName: String = "",
    var name: String = "",
    var start: Double = 0.0,      // detik, video
    var end: Double = 0.0,        // detik, video (0 = pakai durasi penuh)
    var duration: Double = 3.0,   // detik, foto
    var speed: Double = 1.0,      // 0.5..2
    var volume: Int = 100,        // 0..150
    var brightness: Double = 0.0, // -1..1
    var contrast: Double = 1.0,   // 0..2
    var saturation: Double = 1.0, // 0..2
    var temperature: Int = 0,     // -100..100
    // Transisi dari klip ini KE klip berikut
    var transition: Transition = Transition.CUT,
    var reverse: Boolean = false,
    var freeze: Boolean = false,
    var freezeDur: Double = 2.0,
    var kenburns: KenBurns = KenBurns.NONE,
    var blurBg: Boolean = false,
    var hasAudio: Boolean = false,
    var mediaDuration: Double = 0.0 // durasi asli media (video), detik
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("type", type.name); put("fileName", fileName)
        put("name", name); put("start", start); put("end", end)
        put("duration", duration); put("speed", speed); put("volume", volume)
        put("brightness", brightness); put("contrast", contrast)
        put("saturation", saturation); put("temperature", temperature)
        put("transition", transition.name)
        put("reverse", reverse); put("freeze", freeze); put("freezeDur", freezeDur)
        put("kenburns", kenburns.name); put("blurBg", blurBg)
        put("hasAudio", hasAudio); put("mediaDuration", mediaDuration)
    }

    companion object {
        fun fromJson(o: JSONObject): Clip = Clip(
            id = o.optString("id", UUID.randomUUID().toString()),
            type = runCatching { ClipType.valueOf(o.optString("type", "VIDEO")) }.getOrDefault(ClipType.VIDEO),
            fileName = o.optString("fileName", ""),
            name = o.optString("name", ""),
            start = o.optDouble("start", 0.0),
            end = o.optDouble("end", 0.0),
            duration = o.optDouble("duration", 3.0),
            speed = o.optDouble("speed", 1.0),
            volume = o.optInt("volume", 100),
            brightness = o.optDouble("brightness", 0.0),
            contrast = o.optDouble("contrast", 1.0),
            saturation = o.optDouble("saturation", 1.0),
            temperature = o.optInt("temperature", 0),
            transition = runCatching { Transition.valueOf(o.optString("transition", "CUT")) }.getOrDefault(Transition.CUT),
            reverse = o.optBoolean("reverse", false),
            freeze = o.optBoolean("freeze", false),
            freezeDur = o.optDouble("freezeDur", 2.0),
            kenburns = runCatching { KenBurns.valueOf(o.optString("kenburns", "NONE")) }.getOrDefault(KenBurns.NONE),
            blurBg = o.optBoolean("blurBg", false),
            hasAudio = o.optBoolean("hasAudio", false),
            mediaDuration = o.optDouble("mediaDuration", 0.0)
        )
    }
}

data class TextItem(
    var id: String = UUID.randomUUID().toString(),
    var text: String = "",
    var start: Double = 0.0,
    var end: Double = 2.0,
    var pos: TextPos = TextPos.BOTTOM,
    // Ukuran font sebagai % tinggi canvas
    var sizePct: Float = 5f,
    var color: Int = -1, // ARGB putih (0xFFFFFFFF)
    var anim: TextAnim = TextAnim.NONE, // animasi masuk/keluar preset v1.3.0
    var keyframes: Keyframes = Keyframes()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("text", text); put("start", start); put("end", end)
        put("pos", pos.name); put("sizePct", sizePct.toDouble()); put("color", color)
        put("anim", anim.name)
        put("keyframes", keyframes.toJson())
    }

    companion object {
        fun fromJson(o: JSONObject): TextItem = TextItem(
            id = o.optString("id", UUID.randomUUID().toString()),
            text = o.optString("text", ""),
            start = o.optDouble("start", 0.0),
            end = o.optDouble("end", 2.0),
            pos = runCatching { TextPos.valueOf(o.optString("pos", "BOTTOM")) }.getOrDefault(TextPos.BOTTOM),
            sizePct = o.optDouble("sizePct", 5.0).toFloat(),
            color = o.optInt("color", -1),
            anim = runCatching { TextAnim.valueOf(o.optString("anim", "NONE")) }.getOrDefault(TextAnim.NONE),
            keyframes = Keyframes.fromJson(o.optJSONObject("keyframes"))
        )
    }
}

data class ChromaKey(
    var enabled: Boolean = false,
    var color: String = "0x00FF00",
    var similarity: Double = 0.3,
    var blend: Double = 0.1
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("enabled", enabled); put("color", color)
        put("similarity", similarity); put("blend", blend)
    }

    companion object {
        fun fromJson(o: JSONObject?): ChromaKey {
            if (o == null) return ChromaKey()
            return ChromaKey(
                enabled = o.optBoolean("enabled", false),
                color = o.optString("color", "0x00FF00"),
                similarity = o.optDouble("similarity", 0.3),
                blend = o.optDouble("blend", 0.1)
            )
        }
    }
}

data class OverlayItem(
    var id: String = UUID.randomUUID().toString(),
    var type: ClipType = ClipType.IMAGE,
    var fileName: String = "",
    var name: String = "",
    var start: Double = 0.0,
    var end: Double = 2.0,
    // Posisi (% canvas) dan lebar (% lebar canvas)
    var x: Float = 0f, var y: Float = 0f, var w: Float = 25f,
    var opacity: Float = 1f,
    var chroma: ChromaKey = ChromaKey(),
    var keyframes: Keyframes = Keyframes()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("type", type.name); put("fileName", fileName)
        put("name", name); put("start", start); put("end", end)
        put("x", x.toDouble()); put("y", y.toDouble()); put("w", w.toDouble())
        put("opacity", opacity.toDouble())
        put("chroma", chroma.toJson()); put("keyframes", keyframes.toJson())
    }

    companion object {
        fun fromJson(o: JSONObject): OverlayItem = OverlayItem(
            id = o.optString("id", UUID.randomUUID().toString()),
            type = runCatching { ClipType.valueOf(o.optString("type", "IMAGE")) }.getOrDefault(ClipType.IMAGE),
            fileName = o.optString("fileName", ""),
            name = o.optString("name", ""),
            start = o.optDouble("start", 0.0),
            end = o.optDouble("end", 2.0),
            x = o.optDouble("x", 0.0).toFloat(),
            y = o.optDouble("y", 0.0).toFloat(),
            w = o.optDouble("w", 25.0).toFloat(),
            opacity = o.optDouble("opacity", 1.0).toFloat(),
            chroma = ChromaKey.fromJson(o.optJSONObject("chroma")),
            keyframes = Keyframes.fromJson(o.optJSONObject("keyframes"))
        )
    }
}

data class MusicItem(
    var id: String = UUID.randomUUID().toString(),
    var fileName: String = "",
    var name: String = "",
    var kind: String = "music", // "music" | "voiceover"
    var volume: Int = 80,       // 0..150
    var fadeIn: Double = 0.0,
    var fadeOut: Double = 0.0
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("fileName", fileName); put("name", name)
        put("kind", kind); put("volume", volume)
        put("fadeIn", fadeIn); put("fadeOut", fadeOut)
    }

    companion object {
        fun fromJson(o: JSONObject): MusicItem = MusicItem(
            id = o.optString("id", UUID.randomUUID().toString()),
            fileName = o.optString("fileName", ""),
            name = o.optString("name", ""),
            kind = o.optString("kind", "music"),
            volume = o.optInt("volume", 80),
            fadeIn = o.optDouble("fadeIn", 0.0),
            fadeOut = o.optDouble("fadeOut", 0.0)
        )
    }
}

data class Project(
    var clips: MutableList<Clip> = mutableListOf(),
    var texts: MutableList<TextItem> = mutableListOf(),
    var overlays: MutableList<OverlayItem> = mutableListOf(),
    var music: MutableList<MusicItem> = mutableListOf(),
    var ratio: String = "9:16",
    var res: String = "720p",
    var fadeEnabled: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("ratio", ratio); put("res", res); put("fadeEnabled", fadeEnabled)
        put("clips", JSONArray().apply { clips.forEach { put(it.toJson()) } })
        put("texts", JSONArray().apply { texts.forEach { put(it.toJson()) } })
        put("overlays", JSONArray().apply { overlays.forEach { put(it.toJson()) } })
        put("music", JSONArray().apply { music.forEach { put(it.toJson()) } })
    }

    companion object {
        fun fromJson(json: String): Project {
            val o = JSONObject(json)
            val p = Project(
                ratio = o.optString("ratio", "9:16"),
                res = o.optString("res", "720p"),
                fadeEnabled = o.optBoolean("fadeEnabled", false)
            )
            val clips = o.optJSONArray("clips")
            if (clips != null) for (i in 0 until clips.length()) p.clips.add(Clip.fromJson(clips.getJSONObject(i)))
            val texts = o.optJSONArray("texts")
            if (texts != null) for (i in 0 until texts.length()) p.texts.add(TextItem.fromJson(texts.getJSONObject(i)))
            val overlays = o.optJSONArray("overlays")
            if (overlays != null) for (i in 0 until overlays.length()) p.overlays.add(OverlayItem.fromJson(overlays.getJSONObject(i)))
            val music = o.optJSONArray("music")
            if (music != null) for (i in 0 until music.length()) p.music.add(MusicItem.fromJson(music.getJSONObject(i)))
            return p
        }
    }
}
