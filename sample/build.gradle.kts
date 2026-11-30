plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
}

// Single KMP home for the sample: shared UI in commonMain, desktop entry in jvmMain.
// AGP 9's KMP plugin cannot produce APKs, so the installable Android shell (MainActivity +
// app manifest) lives in :sample-android and consumes this module as a library.
kotlin {
    jvmToolchain(25)

    android {
        namespace = "com.viel.compose.popupselector.sample"
        // miuix 0.9.5-beta01 requires Android API 37.2
        compileSdk {
            version = release(37) {
                minorApiLevel = 2
            }
        }
        minSdk = 24
    }

    jvm()

    sourceSets {
        commonMain.dependencies {
            implementation(project(":popupselector"))
            implementation(libs.compose.material3)
            implementation(libs.haze)
            implementation(libs.haze.blur)
            implementation(libs.haze.blur.materials)
            implementation(libs.haze.glass)
            implementation(libs.miuix.blur)
            implementation(libs.miuix.glass)
            implementation(libs.kyant.backdrop)
        }

        // Platform Skia runtime — required for the desktop app window to start at all.
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.viel.compose.popupselector.sample.MainKt"
    }
}
