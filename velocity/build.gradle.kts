plugins {
    id("com.gradleup.shadow")
}

dependencies {
    implementation(project(":common"))
    compileOnly("com.velocitypowered:velocity-api:3.4.0-SNAPSHOT")
    annotationProcessor("com.velocitypowered:velocity-api:3.4.0-SNAPSHOT")
    implementation("org.yaml:snakeyaml:2.3")
    // Historique MySQL (Velocity/Fabric ne fournissent pas de driver)
    implementation("com.zaxxer:HikariCP:6.3.1") { exclude(group = "org.slf4j") }
    implementation("com.mysql:mysql-connector-j:9.1.0") { exclude(group = "com.google.protobuf") }
    implementation("org.bstats:bstats-velocity:3.2.1")
}

tasks.shadowJar {
    archiveBaseName.set("ClientDetectorExtra-Velocity")
    archiveClassifier.set("")
    relocate("org.bstats", "santexfr.libs.metrics.velocity")
}

tasks.jar {
    enabled = false
}

tasks.build {
    dependsOn(tasks.shadowJar)
}

// Version du plugin accessible dans le code (annotation @Plugin)
val generateBuildInfo by tasks.registering {
    val out = layout.buildDirectory.dir("generated/buildinfo")
    val ver = project.version.toString()
    inputs.property("version", ver)
    outputs.dir(out)
    doLast {
        val file = out.get().file("santexfr/velocity/BuildInfo.java").asFile
        file.parentFile.mkdirs()
        file.writeText("package santexfr.velocity;\n\n/** Généré par Gradle. */\npublic final class BuildInfo {\n    public static final String VERSION = \"$ver\";\n\n    private BuildInfo() {}\n}\n")
    }
}

sourceSets.main {
    java.srcDir(generateBuildInfo)
}
