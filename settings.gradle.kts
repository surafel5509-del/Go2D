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

rootProject.name = "Go2D"

// Core engine modules (pure Kotlin/JVM, no Android dependencies)
include(":core")
include(":engine")
include(":tools")

// Android Studio editor application
include(":app")
