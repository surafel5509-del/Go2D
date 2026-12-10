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

// Engine modules (pure JVM / Kotlin where possible so the core is testable off-device).
include(":testkit")
include(":core")
include(":render")
include(":physics")
include(":audio")
include(":assets")
include(":runtime")
include(":editor")

// Android application shell (requires the Android SDK to build).
include(":app")
