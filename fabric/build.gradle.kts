plugins {
    id("net.fabricmc.fabric-loom")
    id("com.gradleup.shadow")
}

val minecraftVersion = "26.3"
val loaderVersion = "0.20.1"
val fabricApiVersion = "0.169.4+26.3"

// Le jar universel contient aussi le code Paper/Velocity, compilé pour Java 21 : seul ce module vise Java 25 (Minecraft 26.x)
tasks.withType<JavaCompile> {
    options.release.set(25)
}

val shade: Configuration by configurations.creating

dependencies {
    minecraft("com.mojang:minecraft:$minecraftVersion")
    implementation("net.fabricmc:fabric-loader:$loaderVersion")
    implementation("net.fabricmc.fabric-api:fabric-api:$fabricApiVersion")

    implementation(project(":common"))
    shade(project(":common"))
    implementation("org.yaml:snakeyaml:2.3")
    shade("org.yaml:snakeyaml:2.3")
    // Historique MySQL (Fabric ne fournit pas de driver)
    implementation("com.zaxxer:HikariCP:6.3.1") { exclude(group = "org.slf4j") }
    shade("com.zaxxer:HikariCP:6.3.1") { exclude(group = "org.slf4j") }
    implementation("com.mysql:mysql-connector-j:9.1.0") { exclude(group = "com.google.protobuf") }
    shade("com.mysql:mysql-connector-j:9.1.0") { exclude(group = "com.google.protobuf") }
    implementation("net.kyori:adventure-text-minimessage:4.24.0")
    shade("net.kyori:adventure-text-minimessage:4.24.0")
    implementation("net.kyori:adventure-text-serializer-legacy:4.24.0")
    shade("net.kyori:adventure-text-serializer-legacy:4.24.0")
    implementation("net.kyori:adventure-text-serializer-gson:4.24.0") {
        exclude(group = "com.google.code.gson") // fourni par Minecraft
    }
    shade("net.kyori:adventure-text-serializer-gson:4.24.0") {
        exclude(group = "com.google.code.gson")
    }
    compileOnly("org.jetbrains:annotations:26.0.2")
    // Text Placeholder API : optionnel, utilisé seulement s'il est installé
    compileOnly("eu.pb4:placeholder-api:3.2.0+26.3")
}

tasks.processResources {
    val props = mapOf("version" to project.version, "minecraft" to minecraftVersion, "loader" to loaderVersion)
    inputs.properties(props)
    filesMatching("fabric.mod.json") {
        expand(props)
    }
}

tasks.shadowJar {
    archiveBaseName.set("ClientDetectorExtra-Fabric")
    archiveClassifier.set("")
    configurations = listOf(shade)
    from(tasks.jar.map { zipTree(it.archiveFile) })
    relocate("net.kyori", "santexfr.libs.kyori")
    exclude("META-INF/maven/**")
}

tasks.jar {
    // Jar Loom intermédiaire (sans les librairies) : seul ClientDetectorExtra-Fabric est à utiliser
    archiveClassifier.set("dev")
}

tasks.build {
    dependsOn(tasks.shadowJar)
}
