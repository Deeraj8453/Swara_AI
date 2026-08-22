/**
 * Phase 2 — Kotlin Multiplatform (KMP) Shared Module
 *
 * This module contains ALL platform-agnostic business logic:
 *   - Domain models (AiModels, AgentTask, Persona)
 *   - Agent framework (AgentOrchestrator, PlannerAgent, ToolAgent)
 *   - Tools (SwaraTools, ToolRegistry)
 *   - Repository interfaces (SettingsRepository, MemoryRepository)
 *   - Core utilities (SwaraLogger, SwaraPlatform)
 *
 * Targets:
 *   - androidTarget() → compiles to Android AAR, consumed by :androidApp
 *   - iosX64(), iosArm64(), iosSimulatorArm64() → XCFramework, consumed by iosApp Xcode project
 */
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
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
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
        }
        androidMain.dependencies {
            // Android-specific deps for the shared module (e.g., for actual implementations)
            implementation(libs.kotlinx.coroutines.android)
        }
        iosMain.dependencies {
            // iOS-specific deps if needed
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
