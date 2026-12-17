plugins {
    // this is necessary to avoid the plugins to be loaded multiple times
    // in each subproject's classloader
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.buildKonfig) apply false
    alias(libs.plugins.kotlinx.atomicfu) apply false
    alias(libs.plugins.androidKotlinMultiplatformLibrary) apply false
    alias(libs.plugins.androidLint) apply false
}

// group:module coordinates replaced by :macos-stubs on macOS
val MACOS_STUBBED_MODULES = listOf(
    "dev.gitlive:firebase-common",
    "dev.gitlive:firebase-auth",
    "dev.gitlive:firebase-firestore",
    "dev.gitlive:firebase-crashlytics",
    "com.viktormykhailiv:health-kmp",
    "io.github.mirzemehdi:kmpnotifier",
    "io.github.kevinnzou:compose-webview-multiplatform",
    "dev.jordond.compass:geocoder-mobile",
    "dev.jordond.compass:autocomplete-mobile",
    "io.github.coredevices.haversine:haversine",
)

subprojects {
    // iosApp was removed; stale iosApp/iosApp.xcodeproj directories in old checkouts make
    // the Kotlin plugin register Xcode check tasks for a project.pbxproj that no longer exists.
    tasks.matching {
        it.name == "convertPbxprojToJson" || it.name == "checkXcodeProjectConfiguration"
    }.configureEach {
        enabled = false
    }

    // Libraries with no macOS artifacts are swapped for no-op stubs on macOS only, so
    // commonMain keeps using their real APIs. See :macos-stubs.
    if (name != "macos-stubs") {
        configurations.configureEach {
            if (name.contains("macos", ignoreCase = true)) {
                resolutionStrategy.dependencySubstitution {
                    MACOS_STUBBED_MODULES.forEach { stubbed ->
                        substitute(module(stubbed)).using(project(":macos-stubs"))
                    }
                }
            }
        }
    }
}
