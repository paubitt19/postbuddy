import org.jetbrains.compose.desktop.application.dsl.TargetFormat

// PostBuddy für den Mac (Compose Desktop). Baut mit ./gradlew :desktopApp:packageDmg eine .dmg.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.compose.multiplatform)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
}

// Versionsnummer der Mac-App: die CI übergibt -PdesktopVersion=1.0.<Build>, macOS verlangt x.y.z mit x > 0.
val desktopVersion = providers.gradleProperty("desktopVersion").orElse("1.0.0").get()

compose.desktop {
    application {
        mainClass = "app.postbuddy.desktop.MainKt"
        // Gemma läuft nativ (außerhalb des Java-Heaps); der Heap braucht nur Bilder und Datenbank.
        jvmArgs += listOf("-Xmx2g", "-Dpostbuddy.version=$desktopVersion", "-Dapple.awt.application.name=PostBuddy")

        nativeDistributions {
            targetFormats(TargetFormat.Dmg)
            packageName = "PostBuddy"
            packageVersion = desktopVersion
            description = "Wählt die besten Fotos eines Ereignisses und baut Instagram- und TikTok-Posts"
            vendor = "PostBuddy"
            // Enthält macos/postbuddy-vision (Apple-Vision-Hilfsprogramm, in der CI mit swiftc gebaut).
            appResourcesRootDir.set(project.layout.projectDirectory.dir("resources"))
            includeAllModules = true
            macOS {
                bundleID = "app.postbuddy.mac"
                iconFile.set(project.file("icon/PostBuddy.icns"))
                dmgPackageVersion = desktopVersion
                infoPlist {
                    extraKeysRawXml = """
                        <key>LSMinimumSystemVersion</key>
                        <string>13.0</string>
                    """.trimIndent()
                }
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    // Ende-zu-Ende-Test (nur mit diesen Variablen aktiv) und viel Speicher für Gemma.
    listOf("PB_E2E_PHOTOS", "PB_E2E_MODEL", "PB_E2E_REPORT", "PB_E2E_CPU", "PB_VISION_HELPER").forEach { key ->
        System.getenv(key)?.let { environment(key, it) }
    }
    maxHeapSize = "2g"
}

dependencies {
    testImplementation(libs.junit)
    testImplementation(compose.desktop.uiTestJUnit4)
}



// --- Kleinere .dmg: Gemma- und ONNX-Bibliotheken nur mit den macOS-Teilen -----------
// litertlm-jvm und onnxruntime bringen native Bibliotheken für Linux und Windows mit
// (zusammen über 300 MB). Auf dem Mac werden die Jars ohne diese Teile neu gepackt.
val isMac = System.getProperty("os.name").startsWith("Mac")
run {
    val fatJars = configurations.detachedConfiguration(
        dependencies.create(libs.litertlm.jvm.get().toString()),
        dependencies.create(libs.onnxruntime.get().toString()),
    ).apply { isTransitive = false }
    val slimJars by tasks.registering(Sync::class) {
        into(layout.buildDirectory.dir("slim-jars"))
        fatJars.resolve().forEach { jar ->
            from(zipTree(jar)) {
                exclude(
                    "com/google/ai/edge/litertlm/jni/linux-*/**",
                    "com/google/ai/edge/litertlm/jni/windows-*/**",
                    "ai/onnxruntime/native/linux-*/**",
                    "ai/onnxruntime/native/win-*/**",
                    "ai/onnxruntime/native/osx-x64/**",
                )
                into(jar.nameWithoutExtension)
            }
        }
    }
    val slimJar = { name: String ->
        tasks.register<Jar>("slim${name.replaceFirstChar { it.uppercase() }}") {
            dependsOn(slimJars)
            archiveFileName.set("$name-slim.jar")
            destinationDirectory.set(layout.buildDirectory.dir("slim"))
            from(slimJars.map { it.destinationDir.resolve(fatJars.resolve().first { f -> f.name.startsWith(name) }.nameWithoutExtension) })
        }
    }
    val slimLitertlm = slimJar("litertlm-jvm")
    val slimOrt = slimJar("onnxruntime")
    if (isMac) {
        configurations.named("runtimeClasspath") {
            exclude(group = "com.google.ai.edge.litertlm", module = "litertlm-jvm")
            exclude(group = "com.microsoft.onnxruntime", module = "onnxruntime")
        }
        dependencies {
            "runtimeOnly"(files(slimLitertlm, slimOrt))
            // Abhängigkeiten von litertlm-jvm, die mit dem Ausschluss sonst wegfielen.
            "runtimeOnly"("org.jetbrains.kotlin:kotlin-reflect:2.4.0")
            "runtimeOnly"(libs.gson)
            "runtimeOnly"(libs.kotlinx.coroutines.core)
        }
    }
}
