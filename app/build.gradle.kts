plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.playmusic.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.playmusic.app"
        minSdk = 24 // Android 7: nhiều box TV vẫn dùng bản này
        targetSdk = 34
        versionCode = (findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (findProperty("versionName") as String?) ?: "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Mặc định chỉ chip arm64 (hầu hết điện thoại từ ~2017) để APK nhẹ, tải cập nhật nhanh hơn.
        // Bản TV/box thêm 32-bit: -Pabis=arm64-v8a,armeabi-v7a (đa số TV, box chạy Android 32-bit)
        ndk { abiFilters += ((findProperty("abis") as String?) ?: "arm64-v8a").split(",") }
    }

    signingConfigs {
        create("release") {
            // Khóa ký cố định, để các bản cập nhật cài đè được lên nhau.
            storeFile = rootProject.file("keystore/playmusic.jks")
            storePassword = "playmusic"
            keyAlias = "playmusic"
            keyPassword = "playmusic"
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
        }
        debug {
            signingConfig = signingConfigs.getByName("release")
        }
    }

    // bài thử chạy trên đúng bản phát hành
    testBuildType = "release"

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true // NewPipeExtractor cần khi minSdk < 33
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    // chặn dùng nhầm hàm của Android mới trên máy Android 7
    lint {
        checkOnly += "NewApi"
        abortOnError = true
    }

    packaging {
        jniLibs { useLegacyPackaging = true }
    }
}

dependencies {
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:core:1.6.1")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.6")

    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")

    // Lấy dữ liệu YouTube ngay trong app (không cần Python), nhanh hơn yt-dlp
    implementation("com.github.teamnewpipe:NewPipeExtractor:v0.27.1")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.0.4")

    // Tách giọng karaoke bằng mô hình Spleeter chạy trên máy
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.20.0")
    // giải nén gói mô hình .tar.bz2 tải từ bản phát hành chính thức của sherpa-onnx
    // giữ 1.20: bản mới hơn gọi hàm không có trên Android 7 (TV và box cũ)
    implementation("org.apache.commons:commons-compress") { version { strictly("1.20") } }

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation("io.github.junkfood02.youtubedl-android:library:0.18.1")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:0.18.1")
}
