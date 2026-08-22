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
            implementation(compose.ui)
            implementation(compose.components.resources)
        }

        androidMain.dependencies {
            // Android-specific coroutines dispatcher
            implementation(libs.coroutines.android)
            // Compose preview tooling (Android only)
            implementation(compose.uiTooling)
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
