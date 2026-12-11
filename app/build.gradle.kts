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
