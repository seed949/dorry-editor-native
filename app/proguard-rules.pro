# Aturan R8 untuk Dorry Editor (dipakai bersama proguard-android-optimize.txt).
# Tujuan: buang class library yang tidak terpakai (termasuk yang membawa
# referensi WebView), sambil menjaga entry point + native bridge tetap utuh.

# Entry point aplikasi (juga dijaga AGP lewat manifest, ditulis eksplisit di sini).
-keep class com.dorry.videoeditor.DorryEditorApp { *; }
-keep class com.dorry.videoeditor.ui.MainActivity { *; }

# FFmpegKit: API dipanggil langsung + JNI native — jangan diobok-obok R8.
-keep class com.arthenica.ffmpegkit.** { *; }
-keepclasseswithmembernames class * {
    native <methods>;
}
