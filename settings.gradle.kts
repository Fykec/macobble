import java.util.Properties

val properties = Properties()
if (file("local.properties").exists()) {
    file("local.properties").inputStream().use { properties.load(it) }
}

pluginManagement {
    repositories {
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        google()
        mavenCentral()
        gradlePluginPortal()
        maven { url = uri("https://jitpack.io") }
    }
}

dependencyResolutionManagement {
    repositories {
        // Patched Compose `ui-macosarm64` (see scripts/build_compose_dpi_patch.sh):
        // Compose Multiplatform 1.13.0 samples scene.density only at window init, so
        // content scales wrongly when a window moves to a display with a different
        // backingScaleFactor. The patch builds the same coordinates locally; this
        // block routes just that one module to the local artifact when present.
        // Use `compose.patch.repo` in local.properties to point elsewhere; delete
        // the local artifact (or this block) to go back to the stock klib.
        val patchRepo = file("local.properties").takeIf { it.exists() }?.let { f ->
            Properties().apply { f.inputStream().use { load(it) } }.getProperty("compose.patch.repo")
        } ?: "${System.getProperty("user.home")}/.m2/repository"
        val patchKlib = File(patchRepo, "org/jetbrains/compose/ui/ui-macosarm64/1.13.0/ui-macosarm64-1.13.0.klib")
        if (patchKlib.exists()) {
            exclusiveContent {
                forRepository {
                    maven {
                        name = "localPatchedComposeUi"
                        url = uri(patchRepo)
                    }
                }
                filter {
                    includeModule("org.jetbrains.compose.ui", "ui-macosarm64")
                }
            }
        }
        if (properties.getProperty("USE_MAVEN_LOCAL") == "true") {
            mavenLocal()
        }
        maven(url = "https://jitpack.io")
        mavenCentral()
        google()
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        mavenLocal()
    }
}

rootProject.name = "libpebbleroot"

include(":libpebble3")
include(":blobdbgen")
include(":blobannotations")
include(":composeApp")
include(":pebble")
include(":util")
include(":mcp")
include(":resampler")
include(":cactus")
include(":macos-stubs")
include(":macosApp")
