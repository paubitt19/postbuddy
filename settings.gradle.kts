pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "PostBuddy"
include(":app")
// Plattformunabhängige Logik (Bewertung, Posts, Prompts): gemeinsam für Android und die Mac-Version.
include(":core")
// Gemeinsamer Code für Android und Mac (Kotlin Multiplatform): Datenbank, Einstellungen, Lernen, Texte.
include(":shared")
// Mac-App (Compose Desktop, .dmg).
include(":desktopApp")
