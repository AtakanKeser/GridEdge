plugins {
    // Lets Gradle download a matching JDK automatically when Java 21 is not installed locally.
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "gridedge"
