// Bản Windows của PlayMusic (dự án Gradle riêng, không cần Android SDK). Dùng chung một phần mã với ../app
pluginManagement { repositories { gradlePluginPortal(); mavenCentral(); google() } }
dependencyResolutionManagement {
    repositories { mavenCentral(); google(); maven("https://jitpack.io") }
}
rootProject.name = "PlayMusicDesktop"
