pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    // Settings plugins are resolved before the project version catalog is available.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        exclusiveContent {
            forRepository { maven("https://jitpack.io") }
            filter {
                includeModule("com.github.gelitenight", "WaveView")
                includeModule("com.github.simoneraffaelli", "datepicker-timeline")
                includeModule("com.github.Raffaa", "AndroidTopSheet")
            }
        }
    }
}

rootProject.name = "MyLenses"
include(":app")
