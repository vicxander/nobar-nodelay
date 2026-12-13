plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.android.lint)
    alias(libs.plugins.detekt)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.kover)
}

kotlin {
    // Targets: every platform this module compiles for. Code in commonMain is shared by all of them.
    android {
        namespace = "com.victordaud.shared"
        compileSdk {
            version = release(37) { minorApiLevel = 1 }
        }
        minSdk = 26
        withHostTestBuilder {}
    }

    // Plain JVM, so the :server module can reuse the protocol, clock and room code.
    jvm()

    val xcfName = "sharedKit"
    iosArm64 { binaries.framework { baseName = xcfName } }
    iosSimulatorArm64 { binaries.framework { baseName = xcfName } }

    sourceSets {
        commonMain {
            dependencies {
                // `api` (not `implementation`) because these types appear in this module's public
                // API (StateFlow, Json, HttpClient, ViewModel), so consumers need them on their classpath.
                api(libs.kotlinx.coroutines.core)
                api(libs.kotlinx.serialization.json)
                api(libs.ktor.client.core)
                api(libs.androidx.lifecycle.viewmodel)
                implementation(libs.ktor.client.websockets)
                implementation(libs.koin.core)
            }
        }

        commonTest {
            dependencies {
                implementation(libs.kotlinx.coroutines.test)
                implementation(libs.kotlin.test)
            }
        }

        androidMain {
            dependencies {
                implementation(libs.ktor.client.okhttp)
                implementation(libs.kotlinx.coroutines.android)
            }
        }

        jvmMain {
            dependencies {
                implementation(libs.ktor.client.okhttp)
            }
        }

        iosMain {
            dependencies {
                implementation(libs.ktor.client.darwin)
            }
        }
    }
}

detekt {
    // Start from detekt's defaults and only override what config/detekt/detekt.yml changes.
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
}

// In a KMP module the plain `detekt` task has no sources: the plugin registers one task per
// source set (detektCommonMainSourceSet, detektAndroidMainSourceSet, ...). Run them all.
tasks.named("detekt") {
    dependsOn(
        tasks.matching { task ->
            task.name.startsWith("detekt") &&
                task.name.endsWith("SourceSet") &&
                !task.name.startsWith("detektBaseline")
        }
    )
}
