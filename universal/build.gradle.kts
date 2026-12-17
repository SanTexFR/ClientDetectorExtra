plugins {
    id("com.gradleup.shadow")
}

// Jar universel : réunit les jars de chaque plateforme (pour Fabric, la dernière version de Minecraft prise en charge). Chaque plateforme ne lit que son propre
// descripteur (plugin.yml, velocity-plugin.json, fabric.mod.json) et ne charge que ses classes.
val platforms = listOf(":paper", ":velocity", ":fabric-26.4", ":bungee")

tasks.shadowJar {
    archiveBaseName.set("ClientDetectorExtra-Universal")
    archiveClassifier.set("")
    platforms.forEach { path ->
        val shadow = project(path).tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar")
        dependsOn(shadow)
        from(shadow.map { zipTree(it.archiveFile) })
    }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

tasks.jar {
    enabled = false
}

tasks.build {
    dependsOn(tasks.shadowJar)
}
