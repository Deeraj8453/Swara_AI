import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.jetbrains.kotlin.android)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.compose.compiler)
}

val googleServicesFile = file("google-services.json")
val hasValidGoogleServices = googleServicesFile.exists() &&
    !googleServicesFile.readText().contains("REPLACE_WITH_REAL_API_KEY")
if (hasValidGoogleServices) {
    apply(plugin = "com.google.gms.google-services")
    apply(plugin = "com.google.firebase.crashlytics")
}

// ── API key helpers (top-level scope) ─────────────
fun localProp(key: String, defaultValue: String = ""): String {
    val env = System.getenv(key)
    if (!env.isNullOrBlank()) return env
    val f = rootProject.file("local.properties")
    if (!f.exists()) return defaultValue
    val p = Properties()
    f.inputStream().use { p.load(it) }
    return p.getProperty(key, defaultValue)
}

android {
    namespace = "com.swara.ai"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.swara.ai"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }

        // ── Backend Configuration ───────────────────────────────────────────────
        buildConfigField("String", "BACKEND_BASE_URL",  "\"${localProp("BACKEND_BASE_URL", "http://10.0.2.2:8000")}\"")
        buildConfigField("String", "SWARA_WS_URL",      "\"${localProp("SWARA_WS_URL", "ws://10.0.2.2:8000/api/v1/chat/ws/stream")}\"")
        
        // ── External Tools API Keys ───────────────────────────────────────────
        buildConfigField("String", "BRAVE_SEARCH_KEY",  "\"${localProp("BRAVE_SEARCH_KEY")}\"")
        buildConfigField("String", "WEATHER_API_KEY",   "\"${localProp("WEATHER_API_KEY")}\"")
    }

    signingConfigs {
        create("release") {
            // Set these via environment variables in CI or local.properties
            storeFile = System.getenv("KEYSTORE_PATH")?.takeIf { it.isNotBlank() }?.let { file(it) }
            storePassword = System.getenv("KEYSTORE_PASSWORD") ?: ""
            keyAlias = System.getenv("KEY_ALIAS") ?: ""
            keyPassword = System.getenv("KEY_PASSWORD") ?: ""
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (!System.getenv("KEYSTORE_PATH").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all {
                it.testLogging {
                    events("failed")
                    exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                    showCauses = true
                    showStackTraces = true
                }
            }
        }
    }
}

dependencies {

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)

    // Koin DI
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.accompanist.permissions)

    // Coroutines
    implementation(libs.coroutines.android)

    // Retrofit & OkHttp
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.okhttp.sse)

    // Image loading
    implementation(libs.coil.compose)

    // Room
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)
    implementation(libs.room.ktx)

    // CameraX & ML Kit
    implementation(libs.androidx.camera.core)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.play.services.mlkit.text.recognition)
    implementation(libs.mlkit.barcode.scanning)

    // Glance (Widget)
    implementation(libs.androidx.glance.appwidget)

    // Billing
    implementation(libs.billing.ktx)

    // Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.analytics)

    // Security
    implementation(libs.androidx.security.crypto)
    implementation(libs.androidx.biometric)          // Phase 47 — BiometricAuthManager
    implementation(libs.play.integrity)              // Phase 47 — IntegrityChecker

    // TensorFlow Lite — on-device wake word inference
    implementation(libs.tflite)
    implementation(libs.tflite.support)
    implementation(libs.tflite.task.audio)

    // WorkManager — background task scheduling
    implementation(libs.work.runtime.ktx)
    implementation(libs.koin.workmanager)

    // Shared KMP Module
    implementation(project(":shared"))

    // ---- Testing ----
    testImplementation(libs.junit)
    testImplementation(libs.mockito.kotlin)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.room.testing)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)

    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
