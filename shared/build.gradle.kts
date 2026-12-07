// Gemeinsamer Code für die Android-App und die Mac-Version (Kotlin Multiplatform).
// Beide Ziele laufen auf der JVM, daher darf commonMain Java-APIs und JVM-Bibliotheken nutzen.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    androidLibrary {
        namespace = "app.postbuddy.shared"
        compileSdk = 36
        minSdk = 31
        // Nötig, damit die Compose-Ressourcen (Texte, Symbole) in der APK landen.
        androidResources.enable = true
        compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
    jvm("desktop") {
        compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":core"))
            api(libs.androidx.room.runtime)
            api(libs.kotlinx.coroutines.core)
            api(libs.androidx.datastore.preferences.core)
            implementation(libs.gson)

            // Oberfläche (Compose Multiplatform): gleiche Screens auf Android und Mac.
            api(libs.jb.compose.runtime)
            api(libs.jb.compose.foundation)
            api(libs.jb.compose.ui)
            api(libs.jb.compose.material3)
            api(libs.jb.compose.material.icons.core)
            api(libs.jb.compose.components.resources)
            api(libs.jb.lifecycle.viewmodel.compose)
            api(libs.jb.lifecycle.runtime.compose)
            api(libs.jb.navigation.compose)
            api(libs.coil.compose)
        }
        androidMain {
            // KSP registriert seine Ausgabe beim neuen Android-KMP-Plugin nicht selbst.
            kotlin.srcDir(layout.buildDirectory.dir("generated/ksp/android/androidMain/kotlin"))
            // VisionModel.kt: gleicher Code für litertlm-android und litertlm-jvm (gleiche API).
            kotlin.srcDir("src/litertlm/kotlin")
            dependencies {
                implementation(libs.androidx.sqlite.framework)
                implementation(libs.litertlm.android)
                implementation(libs.androidx.activity.compose)
                implementation(libs.androidx.core.ktx)
                implementation(libs.androidx.datastore.preferences)
            }
        }
        val desktopMain by getting {
            kotlin.srcDir("src/litertlm/kotlin")
            dependencies {
                implementation(libs.litertlm.jvm)
                implementation(compose.desktop.common)
                // Dispatchers.Main auf dem Desktop (ViewModels, Lifecycle).
                api(libs.kotlinx.coroutines.swing)
                implementation(libs.onnxruntime)
                implementation(libs.metadata.extractor)
                implementation(libs.androidx.sqlite.bundled)
            }
        }
        val desktopTest by getting {
            dependencies {
                implementation(libs.junit)
                implementation(libs.androidx.room.testing)
                implementation(libs.androidx.sqlite.bundled)
            }
        }
    }
}

dependencies {
    add("kspAndroid", libs.androidx.room.compiler)
    add("kspDesktop", libs.androidx.room.compiler)
}

compose.resources {
    publicResClass = true
    packageOfResClass = "app.postbuddy.resources"
    generateResClass = always
}

room {
    // Exportierte Schemas (vorher app/schemas): Grundlage der automatischen Migrationen.
    schemaDirectory("$projectDir/schemas")
}

tasks.matching { it.name == "compileAndroidMain" }.configureEach {
    dependsOn("kspAndroidMain")
}
