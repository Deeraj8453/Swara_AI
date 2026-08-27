/**
 * shared/build.gradle.kts
 *
 * Kotlin Multiplatform shared module.
 * Contains ALL platform-agnostic business logic AND the shared Compose UI.
 *
 * Targets:
 *   - androidTarget()           → Android AAR, consumed by :app
 *   - iosX64/iosArm64/iosSimulatorArm64 → XCFramework, consumed by iosApp Xcode project
 */
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose.compiler)
}

kotlin {
    androidTarget {
        compilations.all {
            kotlinOptions {
                jvmTarget = "17"
            }
        }
    }

    // iOS targets
    iosX64()
    iosArm64()
    iosSimulatorArm64()

    sourceSets {
        commonMain.dependencies {
            // Coroutines & Serialization
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)

            // Compose Multiplatform — shared UI
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.ui)
            implementation(compose.components.resources)
        }

        androidMain.dependencies {
            // Android-specific coroutines dispatcher
            implementation(libs.coroutines.android)
            // Compose activity integration for permissions, etc.
            implementation(libs.androidx.activity.compose)
            // Compose preview tooling (Android only)
            implementation(compose.uiTooling)
            // TFLite
            implementation(libs.tflite)
            implementation(libs.tflite.support)
            // ML Kit for VisionEngine
            implementation(libs.play.services.mlkit.text.recognition)
            implementation(libs.mlkit.barcode.scanning)
            // CameraX
            implementation(libs.androidx.camera.core)
            implementation(libs.androidx.camera.camera2)
            implementation(libs.androidx.camera.lifecycle)
            implementation(libs.androidx.camera.view)
            // Play Billing
            implementation(libs.billing.ktx)
            // Biometric
            implementation(libs.androidx.biometric)
            // OkHttp & Play Integrity
            implementation(libs.okhttp)
            implementation(libs.play.integrity)
            // Room and WorkManager
            implementation(libs.room.runtime)
            implementation(libs.room.ktx)
            implementation(libs.work.runtime.ktx)
            // Datastore and Security
            implementation("androidx.datastore:datastore-preferences:1.0.0")
            implementation("androidx.security:security-crypto:1.1.0-alpha06")
            // GSON, Retrofit, SSE, Coroutines Play Services, ML Kit
            implementation(libs.retrofit.converter.gson)
            implementation(libs.okhttp.sse)
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.0")
            implementation(libs.play.services.mlkit.text.recognition)
            implementation(libs.mlkit.barcode.scanning)
        }

        iosMain.dependencies {
            // iOS-specific dependencies added here as needed
        }
    }
}

android {
    namespace = "com.swara.ai.shared"
    compileSdk = 35
    defaultConfig {
        minSdk = 26
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
