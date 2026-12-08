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


