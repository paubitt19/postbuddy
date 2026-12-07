plugins {
    kotlin("jvm") version "2.4.10"
    application
}

kotlin {
    jvmToolchain(21)
}

sourceSets {
    main {
        kotlin {
            // Die echten App-Dateien direkt mitkompilieren: zeigt, dass sie ohne
            // Änderung auf dem Desktop-JVM laufen (nur litertlm-jvm statt -android).
            srcDir("../../app/src/main/java")
            include(
                "app/postbuddy/ai/VisionModel.kt",
                "app/postbuddy/ai/AiOutput.kt",
                "spike/**",
            )
        }
    }
}

dependencies {
    // Gleiche Version wie die Android-App (gradle/libs.versions.toml: litertlm).
    implementation("com.google.ai.edge.litertlm:litertlm-jvm:0.19.1")
    implementation("com.microsoft.onnxruntime:onnxruntime:1.32.0")
    implementation("com.google.code.gson:gson:2.14.0")
}

application {
    mainClass.set("spike.MainKt")
    applicationDefaultJvmArgs = listOf("-Xmx1g", "-Dstdout.encoding=UTF-8")
}
