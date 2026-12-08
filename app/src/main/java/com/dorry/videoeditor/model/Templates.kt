package com.dorry.videoeditor.model

// ---------------------------------------------------------------------------
// Template sekali ketuk v1.3.0 (dari riset CapCut). Template merangkai
// fitur yang sudah ada menjadi timeline SIAP EDIT — bukan video jadi:
// slot-slot kosong (klip gambar tanpa file) yang tinggal diganti klip
// asli lewat panel Potong -> "Ganti dengan Video/Foto", plus teks
// placeholder gaya subtitle drama. Menerapkan template MENGGANTI proyek
// sekarang (dikonfirmasi dulu lewat dialog di TemplateFragment).
// ---------------------------------------------------------------------------

object Templates {

    const val DRAMA_60 = "drama60"
    const val JEDAG_JEDUG = "jedag"

    /**
     * "Drama 60 detik": rasio 9:16, 6 slot klip 10 detik (total 60 dtk),
     * transisi Dissolve antar slot, 1 teks subtitle drama per slot
     * ("[Dialog adegan N]", putih tebal outline hitam bawah tengah).
     */
    fun drama60(): Project {
        val p = Project(ratio = "9:16", res = "720p")
        var t = 0.0
        for (i in 1..6) {
            val clip = Clip(
                type = ClipType.IMAGE,
                fileName = "",
                name = "Slot $i — ketuk untuk ganti",
                duration = 10.0,
                transition = if (i < 6) Transition.DISSOLVE else Transition.CUT
            )
            p.clips.add(clip)
            p.texts.add(
                TextItem(
                    text = "[Dialog adegan $i]",
                    start = t, end = t + 10.0,
                    pos = TextPos.BOTTOM, sizePct = 5f, color = -1
                )
            )
            // Dissolve "memakan" 0,5 dtk overlap (sama seperti FilterGraph).
            t += 10.0 - if (i < 6) 0.5 else 0.0
        }
        return p
    }

    /**
     * "Jedag-jedug": potongan cepat mengikuti beat — 8 slot pendek
     * (0,5–1 dtk) dengan kecepatan selang-seling (2x / 0,5x / 1x) jadi
     * ritmenya naik-turun, transisi Potong/Geser selang-seling, plus
     * teks "[Beat N]" di tiap slot genap. Total ~6 detik, tinggal
     * digandakan/diperpanjang dengan menambah slot.
     */
    fun jedagJedug(): Project {
        val p = Project(ratio = "9:16", res = "720p")
        val durs = listOf(1.0, 1.0, 0.5, 0.5, 1.0, 0.5, 1.0, 1.0)
        val speeds = listOf(2.0, 0.5, 2.0, 1.0, 2.0, 0.5, 1.0, 2.0)
        var t = 0.0
        for (i in durs.indices) {
            val n = i + 1
            val clip = Clip(
                type = ClipType.IMAGE,
                fileName = "",
                name = "Beat $n — ketuk untuk ganti",
                duration = durs[i],
                speed = speeds[i],
                transition = if (i < durs.size - 1) {
                    if (i % 2 == 0) Transition.CUT else Transition.WIPE
                } else {
                    Transition.CUT
                }
            )
            p.clips.add(clip)
            // Kecepatan memengaruhi durasi efektif (durasi / speed).
            val eff = durs[i] / speeds[i]
            if (n % 2 == 1) {
                p.texts.add(
                    TextItem(
                        text = "[Beat $n]",
                        start = t, end = t + eff,
                        pos = TextPos.BOTTOM, sizePct = 5f, color = -1
                    )
                )
            }
            t += eff
        }
        return p
    }
}
