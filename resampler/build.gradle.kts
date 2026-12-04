
plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    targets.configureEach {
        compilations.configureEach {
            compileTaskProvider.configure {
                compilerOptions {
                    freeCompilerArgs.add("-Xexpect-actual-classes")
                }
            }
        }
    }

    macosArm64()

    sourceSets {
        commonMain.dependencies {
            implementation(libs.serialization)
            implementation(libs.kermit)
            implementation(libs.coroutines)
            implementation(libs.kotlinx.io.core)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
