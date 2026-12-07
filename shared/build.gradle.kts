// Gemeinsamer Code für die Android-App und die Mac-Version (Kotlin Multiplatform).
// Beide Ziele laufen auf der JVM, daher darf commonMain Java-APIs und JVM-Bibliotheken nutzen.
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kmp.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
}

kotlin {
    androidLibrary {
        namespace = "app.postbuddy.shared"
        compileSdk = 36
        minSdk = 31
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
        }
        androidMain {
            // KSP registriert seine Ausgabe beim neuen Android-KMP-Plugin nicht selbst.
            kotlin.srcDir(layout.buildDirectory.dir("generated/ksp/android/androidMain/kotlin"))
            // VisionModel.kt: gleicher Code für litertlm-android und litertlm-jvm (gleiche API).
            kotlin.srcDir("src/litertlm/kotlin")
            dependencies {
                implementation(libs.androidx.sqlite.framework)
                implementation(libs.litertlm.android)
                implementation(libs.androidx.datastore.preferences)
            }
        }
        val desktopMain by getting {
            kotlin.srcDir("src/litertlm/kotlin")
            dependencies {
                implementation(libs.litertlm.jvm)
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

room {
    // Exportierte Schemas (vorher app/schemas): Grundlage der automatischen Migrationen.
    schemaDirectory("$projectDir/schemas")
}

tasks.matching { it.name == "compileAndroidMain" }.configureEach {
    dependsOn("kspAndroidMain")
}
