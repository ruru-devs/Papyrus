import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)

    implementation(libs.kotlinx.serialization.json)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    implementation(libs.okhttp)
    implementation(libs.commonmark)
    implementation(libs.commonmark.tables)
    implementation(libs.commonmark.strikethrough)
    implementation("org.apache.pdfbox:pdfbox:2.0.32")
    implementation("org.xerial:sqlite-jdbc:3.47.1.0")
}

sourceSets {
    main {
        resources.srcDirs("src/main/resources", "../app/src/main/assets")
    }
}

compose.desktop {
    application {
        mainClass = "com.papyrus.desktop.MainKt"
        buildTypes.release.proguard {
            version.set("7.6.1")
            isEnabled.set(true)
            optimize.set(false)
            configurationFiles.from(project.file("proguard-rules.pro"))
        }
        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.AppImage)
            packageName = "Papyrus"
            packageVersion = "0.1.1"
            description = "Offline-first EPUB, PDF, and Markdown reader"
            linux {
                packageName = "papyrus"
            }
        }
    }
}

// Strip non-Linux native libraries (Windows, macOS, FreeBSD) from sqlite-jdbc
tasks.withType<Jar>().configureEach {
    exclude(
        "org/sqlite/native/Windows/**",
        "org/sqlite/native/Mac/**",
        "org/sqlite/native/FreeBSD/**"
    )
}
