pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/")
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "ClientDetectorExtra"

include("common", "paper", "velocity", "fabric", "bungee", "universal")
