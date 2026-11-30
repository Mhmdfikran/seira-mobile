pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositories {
        google()
        // Maven Central answers a CI run with HTTP 429 now and then. This
        // Google-run mirror serves the same files without that limit; Gradle
        // asks Maven Central only for what the mirror lacks.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}

rootProject.name = "seira-android"
include(":core")
include(":app")
