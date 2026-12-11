// SPDX-License-Identifier: AGPL-3.0-or-later
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose)
}

val appVersion = providers.gradleProperty("savekey.version").get()
version = appVersion

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_21) }
}

dependencies {
    implementation(project(":core"))
    implementation(compose.desktop.currentOs)
    implementation(libs.compose.material3)
    testImplementation(libs.junit)
}

// Every operating system's Compose libraries (Skia is native code), never used in this build: they
// make gradle/verification-metadata.xml cover the builds on Linux, Windows and macOS alike.
val allPlatforms: Configuration by configurations.creating
dependencies {
    for (os in listOf(compose.desktop.linux_x64, compose.desktop.linux_arm64, compose.desktop.windows_x64,
                      compose.desktop.windows_arm64, compose.desktop.macos_x64, compose.desktop.macos_arm64)) {
        allPlatforms(os)
    }
}

tasks.jar {
    manifest { attributes("Implementation-Title" to "SaveKey", "Implementation-Version" to appVersion) }
}

compose.desktop {
    application {
        mainClass = "io.github.soloincode.savekey.desktop.MainKt"
        // The Java runtime bundled with the app: the exact JDK named in tools/jdk-version.txt.
        // CI sets SAVEKEY_RUNTIME_JDK; without it, the JDK that runs Gradle is used.
        providers.environmentVariable("SAVEKEY_RUNTIME_JDK").orNull?.let { javaHome = it }

        nativeDistributions {
            packageName = "SaveKey"
            packageVersion = appVersion
            description = "KeePass password manager"
            vendor = "Solo-in-Code"
            copyright = "Solo-in-Code. AGPL-3.0-or-later; the logo is all rights reserved."
            licenseFile.set(rootProject.file("LICENSE"))
            // The Java modules the app needs (./gradlew :app:suggestRuntimeModules), plus XML for
            // the KeePass engine and HTTP for website icons.
            modules("java.instrument", "java.naming", "java.net.http", "java.sql", "java.xml", "jdk.unsupported")
        }
    }
}

// The universal Linux package (tools/linux/package.sh): the app folder from createDistributable,
// with install.sh, the menu entry, AppStream metadata and the icon, as dist/SaveKey-linux-<arch>.tar.gz.
// Gradle writes the archive, not the system's tar and gzip, so it comes out the same everywhere.
val appFolder = layout.buildDirectory.dir("compose/binaries/main/app/SaveKey")
val linuxArch = providers.gradleProperty("savekey.linuxArch").orElse(
    providers.systemProperty("os.arch").map { if (it == "amd64") "x86_64" else it },
)

// jpackage lists the jars in the launcher's settings in the order the file system gives them. Keep
// the app's own jar and the main class first and sort the rest, so the file is the same everywhere.
val launcherSettings = tasks.register("linuxLauncherSettings") {
    dependsOn("createDistributable")
    val input = appFolder.map { it.file("lib/app/SaveKey.cfg") }
    val output = layout.buildDirectory.file("linux-package/SaveKey.cfg")
    inputs.file(input)
    outputs.file(output)
    doLast {
        val lines = input.get().asFile.readLines()
        check(lines[1].startsWith("app.classpath=\$APPDIR/app-") && lines[2].startsWith("app.mainclass=")) {
            "Unexpected layout of SaveKey.cfg"
        }
        val (jars, other) = lines.drop(3).partition { it.startsWith("app.classpath=") }
        output.get().asFile.writeText((lines.take(3) + jars.sorted() + other).joinToString("\n", postfix = "\n"))
    }
}

tasks.register<Tar>("linuxPackage") {
    dependsOn("createDistributable")
    val name = linuxArch.map { "SaveKey-linux-$it" }
    archiveFileName.set(name.map { "$it.tar.gz" })
    destinationDirectory.set(rootProject.layout.projectDirectory.dir("dist"))
    compression = Compression.GZIP
    val id = "io.github.soloincode.SaveKey"
    val linux = rootProject.layout.projectDirectory.dir("packaging/linux")
    into(name) {
        from(appFolder) {
            into("app")
            exclude("lib/app/SaveKey.cfg")
        }
        from(launcherSettings) { into("app/lib/app") }
        from(linux.file("$id.desktop")) { into("share/applications") }
        from(linux.file("$id.metainfo.xml")) { into("share/metainfo") }
        from(rootProject.file("branding/savekey-icon.svg")) {
            into("share/icons/hicolor/scalable/apps")
            rename { "$id.svg" }
        }
        from(linux.file("install.sh"), rootProject.file("LICENSE"))
        from(rootProject.file("branding/README.md")) { rename { "LOGO.md" } }
    }
    // Programs keep their execute permission; nothing depends on the checkout's umask.
    eachFile { permissions { unix(if (file.canExecute()) "rwxr-xr-x" else "rw-r--r--") } }
    dirPermissions { unix("rwxr-xr-x") }
}
