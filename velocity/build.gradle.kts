plugins {
    id("com.gradleup.shadow")
}

dependencies {
    implementation(project(":common"))
    compileOnly("com.velocitypowered:velocity-api:3.4.0-SNAPSHOT")
    annotationProcessor("com.velocitypowered:velocity-api:3.4.0-SNAPSHOT")
    implementation("org.yaml:snakeyaml:2.3")
}

tasks.shadowJar {
    archiveBaseName.set("ClientDetectorExtra-Velocity")
    archiveClassifier.set("")
    relocate("org.yaml.snakeyaml", "santexfr.libs.snakeyaml")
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
