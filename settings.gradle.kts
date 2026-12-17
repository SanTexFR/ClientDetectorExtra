pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/")
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "ClientDetectorExtra"

include("common", "paper", "velocity", "bungee", "universal")

// Un jar Fabric par version de Minecraft, construit à partir du même code (fabric/src)
val fabricVersions = listOf("26.1", "26.2", "26.3", "26.4")
fabricVersions.forEach { version ->
    include("fabric-$version")
    project(":fabric-$version").projectDir = file("fabric/versions/$version")
}
