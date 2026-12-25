import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "1.9.24"
    id("org.jetbrains.compose") version "1.6.11"
}

// Vom Workflow gesetzt (wie bei der Android-App)
val buildNumber = (findProperty("buildNumber") as String?)?.toIntOrNull() ?: 1
val appVersion = (findProperty("appVersion") as String?)?.takeIf { it.isNotBlank() } ?: "1.0.$buildNumber"
val updateRepo = (findProperty("updateRepo") as String?) ?: ""

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    // Knöpfe in der Taskleisten-Vorschau (Windows)
    implementation("net.java.dev.jna:jna-platform:5.14.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.8.1")
    implementation("org.json:json:20240303")
    // QR-Code zum Koppeln
    implementation("com.google.zxing:core:3.5.3")
    // Abspielen: FFmpeg (MP3, M4A, FLAC, OGG, OPUS, WAV …) über JavaCV, nur die Windows-Teile
    implementation("org.bytedeco:javacv:1.5.10") {
        // Bild-/Kamera-Bibliotheken braucht ein Musikplayer nicht
        listOf("opencv", "openblas", "flycapture", "libdc1394", "libfreenect", "libfreenect2", "librealsense", "librealsense2",
            "videoinput", "artoolkitplus", "flandmark", "leptonica", "tesseract").forEach { exclude(group = "org.bytedeco", module = it) }
    }
    implementation("org.bytedeco:javacpp:1.5.10:windows-x86_64")
    implementation("org.bytedeco:ffmpeg:6.1.1-1.5.10")
    implementation("org.bytedeco:ffmpeg:6.1.1-1.5.10:windows-x86_64")
}

// Version und Update-Quelle in die App schreiben
val genDir = layout.buildDirectory.dir("generated/buildinfo")
val genInfo = tasks.register("genBuildInfo") {
    inputs.property("build", buildNumber)
    inputs.property("version", appVersion)
    inputs.property("repo", updateRepo)
    outputs.dir(genDir)
    doLast {
        val f = genDir.get().file("de/musikplayer/desktop/BuildInfo.kt").asFile
        f.parentFile.mkdirs()
        f.writeText(
            "package de.musikplayer.desktop\n\n" +
                "/** Vom Build erzeugt. */\nobject BuildInfo {\n" +
                "    const val BUILD = $buildNumber\n" +
                "    const val VERSION = \"$appVersion\"\n" +
                "    const val REPO = \"$updateRepo\"\n}\n"
        )
    }
}
kotlin.sourceSets.getByName("main").kotlin.srcDir(genDir)
tasks.named("compileKotlin") { dependsOn(genInfo) }

compose.desktop {
    application {
        mainClass = "de.musikplayer.desktop.MainKt"
        nativeDistributions {
            targetFormats(TargetFormat.Msi)
            packageName = "Rolofy"
            // Mitgeliefertes Syncthing (resources/windows/syncthing.exe, holt der Build) – nur genutzt, wenn keins installiert ist
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))
            // MSI verlangt Zahlen a.b.c (c ≤ 65535); die Build-Nummer wächst immer
            packageVersion = "1.0.$buildNumber"
            description = "Rolofy für Windows – Musik vom Handy hören und steuern"
            vendor = "Rolofy"
            modules("java.logging", "java.management", "java.naming", "jdk.unsupported", "jdk.httpserver", "jdk.crypto.ec")
            windows {
                // Gleich lassen! Daran erkennt Windows, dass ein neues MSI die alte Version ersetzt.
                upgradeUuid = "6f1d2c8e-5b7a-4f3e-9c41-2a8d7e5b9f10"
                // Gleiches Symbol wie die Handy-App
                iconFile.set(project.file("icon.ico"))
                menuGroup = "Rolofy"
                shortcut = true
                menu = true
                perUserInstall = true
                dirChooser = false
            }
        }
    }
}
