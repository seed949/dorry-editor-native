package com.dorry.videoeditor.ui

import com.dorry.videoeditor.model.Clip

/**
 * Nama bersih untuk ditampilkan di timeline & panel Potong.
 * Nama file hasil impor mentah ("m_<waktu>_<hash>.mp4") tidak pernah
 * ditampilkan apa adanya — diganti "Klip N". Nama lain tampil tanpa ekstensi.
 */
fun displayClipName(clip: Clip, index: Int): String {
    val raw = clip.name.ifEmpty { clip.fileName }
    if (raw.matches(Regex("m_\\d+_[0-9a-f]+\\.[A-Za-z0-9]+"))) return "Klip ${index + 1}"
    val dot = raw.lastIndexOf('.')
    return if (dot > 0) raw.substring(0, dot) else raw
}
