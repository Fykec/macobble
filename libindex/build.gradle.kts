
import java.util.Properties

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

room {
    schemaDirectory("schema")
}

val properties = Properties().apply {
    try {
        load(rootDir.resolve("local.properties").reader())
    } catch (e: Exception) {
        println("local.properties file not found")
    }
}

kotlin {

// Target declarations - add or remove as needed below. These define
// which platforms this KMP module supports.
// See: https://kotlinlang.org/docs/multiplatform-discover-project.html#targets
    macosArm64()

    sourceSets {
        all {
            languageSettings {
                optIn("kotlinx.cinterop.ExperimentalForeignApi")
                optIn("kotlin.time.ExperimentalTime")
                optIn("kotlin.uuid.ExperimentalUuidApi")
            }
        }
        commonMain {
            dependencies {
                implementation(libs.kotlinx.io.core)
                implementation(libs.coroutines)
                implementation(libs.ktor.client.core)
                implementation(libs.kermit)
                implementation(libs.serialization)
                implementation(libs.kable)
                implementation(libs.koin.core)
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.contentNegotiation)
                implementation(libs.ktor.client.encoding)
                implementation(libs.ktor.client.serialization.json)
                implementation(libs.ktor.client.logging)
                implementation(libs.webview)
                implementation(libs.uri)
                implementation(libs.coredevices.haversine)
                implementation(project(":cactus"))
                implementation(project(":libpebble3"))
                implementation(project(":index-ai"))
                implementation(libs.kmpio)
                api(libs.room.runtime)
                implementation(libs.sqlite.bundled)
                api(libs.settings)
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(libs.compose.material3)
                implementation(compose.materialIconsExtended)
            }
        }

        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
            }
        }


        macosMain.dependencies {
            implementation(project(":macos-stubs"))
        }
    }

}

dependencies {
    add("kspMacosArm64", libs.room.compiler)
}
