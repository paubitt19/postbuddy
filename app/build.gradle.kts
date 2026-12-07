plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// ---------------------------------------------------------------------------
// Versionierung: Die CI übergibt -PversionCode=<Build-Nummer>.
// versionName = "<versionBase>.<versionCode>", z. B. "0.1.17".
// ---------------------------------------------------------------------------
val buildNumber = providers.gradleProperty("versionCode").orElse("1").get().toInt()
val versionBase = providers.gradleProperty("postbuddy.versionBase").orElse("0.1").get()

// ---------------------------------------------------------------------------
// Signing: Werte kommen ausschließlich aus Umgebungsvariablen (in der CI aus
// GitHub Secrets). Ohne diese Variablen wird das Release-APK unsigniert gebaut;
// die CI bricht in dem Fall vorher mit einer verständlichen Meldung ab.
// ---------------------------------------------------------------------------
val keystorePath: String? = System.getenv("PB_KEYSTORE_PATH")

android {
    namespace = "app.postbuddy"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.postbuddy"
        minSdk = 31
        targetSdk = 36
        versionCode = buildNumber
        versionName = "$versionBase.$buildNumber"

        // Nur 64-Bit-ARM (S24+ und praktisch alle aktuellen Handys). Spart viele
        // MB, weil MediaPipe und ML Kit native Bibliotheken pro ABI mitbringen.
        ndk { abiFilters += "arm64-v8a" }
    }

    androidResources {
        // TFLite-Modelle werden per Memory-Mapping geladen und dürfen daher
        // in der APK nicht komprimiert sein.
        noCompress += "tflite"
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                val storePw = System.getenv("PB_KEYSTORE_PASSWORD")
                storeFile = file(keystorePath)
                storePassword = storePw
                // Alias und Schlüssel-Passwort sind optional: Standard ist "postbuddy"
                // bzw. dasselbe Passwort wie der Keystore (bei PKCS12 üblich).
                keyAlias = System.getenv("PB_KEY_ALIAS")?.takeIf { it.isNotBlank() } ?: "postbuddy"
                keyPassword = System.getenv("PB_KEY_PASSWORD")?.takeIf { it.isNotBlank() } ?: storePw
            }
        }
    }

    buildTypes {
        release {
            // R8 bleibt vorerst aus: spätere ML-Bibliotheken (MediaPipe/LiteRT)
            // nutzen Reflection/JNI und bräuchten sonst viele keep-Regeln.
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            // Debug- und Release-Version können parallel installiert sein.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

tasks.withType<Test>().configureEach {
    // Für CalibrationTest: Ordner mit echten Fotos (nur lokal, nie im Repository).
    System.getenv("PB_CALIB_DIR")?.let { environment("PB_CALIB_DIR", it) }
}

ksp {
    // Room exportiert sein Schema, damit spätere Migrationen nachvollziehbar sind.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.documentfile)
    implementation(libs.coil.compose)
    implementation(libs.androidx.exifinterface)

    // On-Device-Bildanalyse (Etappe 2)
    implementation(libs.mediapipe.tasks.vision) // Bild-Embeddings für Serien/Duplikate
    implementation(libs.mlkit.face.detection) // Gesichter + Augen offen/zu (gebündelt, offline)
    implementation(libs.kotlinx.coroutines.play.services) // Task.await() für ML Kit
    implementation(libs.litertlm.android) // Gemma 4 E2B (Bild+Text) auf dem Gerät
    implementation(libs.litert) // MobileFaceNet: Gesichter wiedererkennen ("Das bin ich")

    testImplementation(libs.junit)
}
