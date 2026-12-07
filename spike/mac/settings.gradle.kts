// Eigenständiges Test-Projekt (Etappe 0 der Mac-Version), unabhängig vom Android-Build.
pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "postbuddy-mac-spike"
