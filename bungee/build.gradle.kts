plugins {
    id("com.gradleup.shadow")
}

dependencies {
    implementation(project(":common"))
    compileOnly("net.md-5:bungeecord-api:1.21-R0.4")
    implementation("org.yaml:snakeyaml:2.3")
    implementation("org.bstats:bstats-bungeecord:3.2.1")
    // BungeeCord n'utilise pas Adventure : MiniMessage est embarqué et converti en texte classique
    implementation("net.kyori:adventure-text-minimessage:4.24.0")
    implementation("net.kyori:adventure-text-serializer-legacy:4.24.0")
    // Historique MySQL (BungeeCord ne fournit pas de driver)
    implementation("com.zaxxer:HikariCP:6.3.1") { exclude(group = "org.slf4j") }
    implementation("com.mysql:mysql-connector-j:9.1.0") { exclude(group = "com.google.protobuf") }
}

tasks.processResources {
    val props = mapOf("version" to project.version)
    inputs.properties(props)
    filesMatching("bungee.yml") {
        expand(props)
    }
}

tasks.shadowJar {
    archiveBaseName.set("ClientDetectorExtra-Bungee")
    archiveClassifier.set("")
    relocate("org.bstats", "santexfr.libs.metrics.bungee")
    relocate("net.kyori", "santexfr.libs.kyori")
}

tasks.jar {
    enabled = false
}

tasks.build {
    dependsOn(tasks.shadowJar)
}
