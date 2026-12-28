import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.0.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
    id("org.jetbrains.compose") version "1.7.3"
}

val appVersion = (findProperty("versionName") as String?) ?: "1.0.0"

// ---- mã dùng chung với bản Android: chép nguyên file, không sửa ----
val android = file("../app/src/main")
val sharedCode by tasks.registering(Sync::class) {
    from(android.resolve("java")) {
        include(
            "com/playmusic/app/models/Models.kt",
            "com/playmusic/app/data/local/Taste.kt",
            "com/playmusic/app/data/repository/Lyrics.kt",
            "com/playmusic/app/data/repository/NewPipeSource.kt",
            "com/playmusic/app/karaoke/SpleeterCore.java",
            "com/playmusic/app/player/AudioCore.java",
            "com/playmusic/app/ui/theme/Theme.kt",
            "com/playmusic/app/ui/player/KaraokeStage.kt",
        )
    }
    into(layout.buildDirectory.dir("shared/code"))
}
val sharedRes by tasks.registering(Sync::class) {
    from(android.resolve("res/font")) { into("font") }
    from(android.resolve("res/drawable-nodpi/logo.png"))
    into(layout.buildDirectory.dir("shared/res"))
    val v = appVersion
    inputs.property("version", v)
    doLast { destinationDir.resolve("version.txt").writeText(v) }
}
sourceSets.main {
    java.srcDir(sharedCode)
    kotlin.srcDir(sharedCode)
    resources.srcDir(sharedRes)
}

// ffmpeg và thư viện AI đặt thẳng vào thư mục cài đặt. Không bung ra lúc chạy: Java trên Windows
// không nạp được thư viện nằm trong đường dẫn có dấu (ví dụ tên người dùng "Nguyễn").
val os = org.gradle.internal.os.OperatingSystem.current()
val ortFull by configurations.creating
val ffmpegFull by configurations.creating { isTransitive = false }
val ortSlim by tasks.registering(Jar::class) {
    archiveBaseName = "onnxruntime-slim"
    from({ ortFull.map { zipTree(it) } })
    exclude("ai/onnxruntime/native/**", "META-INF/*.SF", "META-INF/*.RSA")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}
val nativeFiles by tasks.registering(Sync::class) {
    from({ ffmpegFull.map { zipTree(it) } }) {
        include(if (os.isWindows) "org/bytedeco/ffmpeg/windows-x86_64/*" else "org/bytedeco/ffmpeg/linux-x86_64/*")
        exclude("**/jni*", "**/libjni*", "**/*.pc", "**/*.cmake")
        eachFile { path = "common/$name"; if (!name.contains('.')) permissions { unix("755") } }
    }
    from({ ortFull.map { zipTree(it) } }) {
        include(if (os.isWindows) "ai/onnxruntime/native/win-x64/*.dll" else "ai/onnxruntime/native/linux-x64/*.so")
        eachFile { path = "common/$name" }
    }
    // thư viện C++ của Microsoft mà phần AI cần; máy mới cài Windows có thể chưa có
    if (os.isWindows) from(File(System.getenv("SystemRoot"), "System32")) {
        include("vcruntime140.dll", "vcruntime140_1.dll", "msvcp140.dll", "msvcp140_1.dll")
        into("common")
    }
    includeEmptyDirs = false
    into(layout.buildDirectory.dir("native"))
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.8.1")
    implementation("org.json:json:20240303")
    implementation("com.github.teamnewpipe:NewPipeExtractor:v0.27.1")
    implementation("org.apache.commons:commons-compress:1.27.1")
    ortFull("com.microsoft.onnxruntime:onnxruntime:1.20.0")
    implementation(files(ortSlim))
    // ffmpeg: đọc mọi loại nhạc, video, nén AAC
    ffmpegFull("org.bytedeco:ffmpeg:8.1.2-1.5.14:" + if (os.isWindows) "windows-x86_64" else "linux-x86_64")
}


compose.desktop {
    application {
        mainClass = "com.playmusic.app.MainKt"
        jvmArgs += listOf("-Xmx1500m", "-Dfile.encoding=UTF-8")
        buildTypes.release.proguard { isEnabled = false }
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "PlayMusic"
            packageVersion = appVersion
            description = "Nghe nhạc, YouTube và karaoke"
            vendor = "PlayMusic"
            includeAllModules = true
            appResourcesRootDir.set(layout.dir(nativeFiles.map { it.destinationDir }))
            windows {
                iconFile = file("icon.ico")
                menuGroup = "PlayMusic"
                menu = true
                shortcut = true
                dirChooser = true
                // không đổi: nhờ mã này bản mới cài đè lên bản cũ
                upgradeUuid = "6b0f2c1e-5d0b-4a5e-9a53-2f6f3a7c9d10"
            }
        }
    }
}
kotlin { compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 } }
java { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }

// Compose chép thư mục này vào bản đóng gói
tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(nativeFiles) }
