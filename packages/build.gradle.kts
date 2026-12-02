plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
}

/*
 * Device package model and operations used by the Android app (in-process,
 * through Shizuku). Upstream Canta also shares this module with its desktop
 * and web clients; Cana builds the Android app only.
 */
kotlin {
    jvmToolchain(libs.versions.jvm.get().toInt())

    android {
        namespace = "io.github.samolego.canta.packages"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()

        withHostTest {
            // android.util.Log and friends return defaults instead of throwing.
            isReturnDefaultValues = true
        }

        optimization {
            consumerKeepRules.publish = true
            consumerKeepRules.files.add(project.file("consumer-rules.pro"))
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.serialization.protobuf)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        androidMain.dependencies {
            implementation(libs.androidx.core.ktx)
            implementation(libs.hiddenapibypass)
            compileOnly(project(":hiddenApiStubs"))
        }
    }
}
