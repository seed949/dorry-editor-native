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

    buildTypes {
        release {
            isMinifyEnabled = false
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
    // Pratinjau video (Media3/ExoPlayer).
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    // Export MP4 (FFmpeg prebuilt AAR, tanpa build NDK).
    // PENTING: upstream com.arthenica dihapus dari Maven Central April 2025;
    // dipakai fork terpelihara dengan paket/API yang sama persis.
    // Varian -gpl dipakai karena encoder libx264 (yang dipakai graph export
    // terverifikasi dari versi web) hanya ada di varian GPL. Repo ini publik,
    // jadi kewajiban copyleft GPL terpenuhi lewat kode sumber terbuka.
    implementation("dev.ffmpegkit-maintained:ffmpeg-kit-full-gpl:8.1.7")
}
