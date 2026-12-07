// Plattformunabhängiger Kern von PostBuddy: reine Kotlin/JVM-Logik ohne Android-APIs.
// Wird von der Android-App und der Mac-Version (Compose Desktop) gemeinsam genutzt.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.gson)
    testImplementation(libs.junit)
}

tasks.withType<Test>().configureEach {
    // Für CalibrationTest: Ordner mit echten Fotos (nur lokal, nie im Repository).
    System.getenv("PB_CALIB_DIR")?.let { environment("PB_CALIB_DIR", it) }
}
