
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlinx.atomicfu)
}

kotlin {
    macosArm64()

    sourceSets {
        all {
            languageSettings {
                optIn("kotlin.uuid.ExperimentalUuidApi")
                optIn("androidx.compose.material3.ExperimentalMaterial3Api")
                optIn("androidx.compose.foundation.layout.ExperimentalLayoutApi")
                optIn("kotlin.time.ExperimentalTime")
                optIn("androidx.compose.material3.ExperimentalMaterial3ExpressiveApi")
            }
        }
        commonMain {
            dependencies {
                implementation(project(":libpebble3"))
                implementation(libs.health.kmp)
                implementation(libs.highlights)
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(libs.compose.material3)
                implementation(compose.materialIconsExtended)
                implementation(libs.koin.core)
                implementation(libs.koin.compose)
                implementation(libs.koin.compose.viewmodel)
                implementation(compose.components.resources)
                implementation(libs.androidx.navigation.compose)
                implementation(libs.paging.compose)
                implementation(compose.components.uiToolingPreview)
                implementation(libs.kotlinx.io.core)
                implementation(libs.kermit)
                implementation(project(":util"))
                implementation(libs.serialization)
                implementation(libs.kotlinx.datetime)
                implementation(libs.settings)
                implementation(libs.settings.test)
                implementation(libs.settings.serialization)
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.contentNegotiation)
                implementation(libs.ktor.client.serialization.json)
                implementation(libs.coil)
                implementation(libs.coil.ktor)
                implementation(libs.webview)
                implementation(libs.backhandler)
                api(libs.uri)
                implementation(libs.firebase.crashlytics)
                implementation(libs.firebase.auth)
                implementation(libs.firebase.firestore)
                api(project(":cactus"))
                api(libs.algolia)
                implementation(libs.reorderable)
                implementation(libs.compass.geocoder)
                implementation(libs.compass.geocoder.mobile)
                implementation(libs.compass.autocomplete)
                implementation(libs.compass.autocomplete.mobile)
                implementation(project(":libindex"))
            }
        }

        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.coroutines.test)
                implementation(libs.ktor.client.mock)
            }
        }

    }

}

compose.resources {
    packageOfResClass = "coreapp.pebble.generated.resources"
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions {
        freeCompilerArgs.addAll(listOf(
            "-P",
            "plugin:androidx.compose.compiler.plugins.kotlin:reportsDestination=" +
                    project.buildDir.absolutePath + "/compose_metrics",
            "-P",
            "plugin:androidx.compose.compiler.plugins.kotlin:metricsDestination=" +
                    project.buildDir.absolutePath + "/compose_metrics"
        ))
    }
}
