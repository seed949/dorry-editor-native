plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.dorry.videoeditor"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.dorry.videoeditor"
        minSdk = 30
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0-native"
        // ffmpeg-kit membawa .so untuk semua ABI; batasi ke yang dipakai HP
        // modern supaya ukuran APK tidak membengkak.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    // Tanda tangan release permanen (CN=Seed9496): keystore + password hanya
    // dari GitHub Secrets (env DORRY_KEYSTORE_*); tanpa itu, fallback ke debug
    // signing supaya build lokal tetap jalan (CI selalu menyediakan secret).
    signingConfigs {
        create("release") {
            val ksPath = System.getenv("DORRY_KEYSTORE_PATH")
            val ksPass = System.getenv("DORRY_KEYSTORE_PASSWORD")
            val kAlias = System.getenv("DORRY_KEY_ALIAS")
            val kPass = System.getenv("DORRY_KEY_PASSWORD")
            if (ksPath != null && ksPass != null && kAlias != null && kPass != null) {
                storeFile = file(ksPath)
                storePassword = ksPass
                keyAlias = kAlias
                keyPassword = kPass
            } else {
                println("PERINGATAN: DORRY_KEYSTORE_* tidak diset — release memakai debug signing (hanya untuk build lokal).")
            }
        }
    }

    buildTypes {
        release {
            // R8 aktif: membuang class library yang tidak terpakai — termasuk
            // androidx.core.text.util.LinkifyCompat yang membawa string
            // "android/webkit/WebView" ke dex (sumber kedua setelah media3-ui).
            // Tanpa R8, dex debug mengandung referensi WebView dan gagal Verify.
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (
                System.getenv("DORRY_KEYSTORE_PATH") != null &&
                System.getenv("DORRY_KEYSTORE_PASSWORD") != null &&
                System.getenv("DORRY_KEY_ALIAS") != null &&
                System.getenv("DORRY_KEY_PASSWORD") != null
            ) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    // Pratinjau video (Media3/ExoPlayer) — TANPA media3-ui: PlayerView membawa
    // WebViewSubtitleOutput (subclass android.webkit.WebView) sehingga dex
    // mengandung referensi WebView. Pratinjau memakai SurfaceView mentah
    // (lihat MainActivity) + player.setVideoSurfaceView().
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    // Export MP4 (FFmpeg prebuilt AAR, tanpa build NDK).
    // PENTING: upstream com.arthenica dihapus dari Maven Central April 2025;
    // dipakai fork terpelihara dengan paket/API yang sama persis.
    // Varian -gpl dipakai karena encoder libx264 (yang dipakai graph export
    // terverifikasi dari versi web) hanya ada di varian GPL. Repo ini publik,
    // jadi kewajiban copyleft GPL terpenuhi lewat kode sumber terbuka.
    implementation("dev.ffmpegkit-maintained:ffmpeg-kit-full-gpl:8.1.7")
    // POM fork FFmpegKit TIDAK mendeklarasikan smart-exception, padahal
    // AbstractSession dkk. memakai com.arthenica.smartexception.java.Exceptions.
    // Tanpa baris ini R8 gagal ("Missing class ... Exceptions") dan — lebih
    // penting — kode itu crash NoClassDefFoundError saat jalan di HP.
    implementation("com.arthenica:smart-exception-java:0.2.1")
}
