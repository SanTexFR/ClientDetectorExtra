plugins {
    id("com.gradleup.shadow")
}

dependencies {
    implementation(project(":common"))
    compileOnly("io.papermc.paper:paper-api:1.21.8-R0.1-SNAPSHOT")
    compileOnly("me.clip:placeholderapi:2.11.6")
    implementation("com.cjcrafter:foliascheduler:0.7.2")
    implementation("fr.mrmicky:fastboard:2.1.5")
    implementation("org.bstats:bstats-bukkit:3.2.1")
    implementation("com.zaxxer:HikariCP:6.3.1") {
        exclude(group = "org.slf4j")
    }
}

tasks.processResources {
    val props = mapOf("version" to project.version)
    inputs.properties(props)
    filteringCharset = "UTF-8"
    filesMatching("plugin.yml") {
        expand(props)
    }
}

tasks.shadowJar {
    archiveBaseName.set("ClientDetectorExtra-Paper")
    archiveClassifier.set("")
    relocate("com.cjcrafter.foliascheduler", "santexfr.libs.foliascheduler")
    relocate("fr.mrmicky.fastboard", "santexfr.libs.fastboard")
    relocate("org.bstats", "santexfr.libs.metrics")
    relocate("com.zaxxer.hikari", "santexfr.libs.hikari")
}

tasks.jar {
    // Jar sans dépendances, inutilisable seul : seul le jar shadow (ClientDetectorExtra-Paper) est produit
    enabled = false
}

tasks.build {
    dependsOn(tasks.shadowJar)
}
