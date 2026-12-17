// Le projet racine ne produit aucun jar : les jars à utiliser sont dans paper/build/libs et universal/build/libs
import com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar

plugins {
    id("com.gradleup.shadow") version "9.2.2" apply false
    id("net.fabricmc.fabric-loom") version "1.20.2" apply false
}

subprojects {
    apply(plugin = "java")

    group = rootProject.group
    version = rootProject.version

    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
        maven("https://repo.codemc.io/repository/maven-public/")
        maven("https://repo.extendedclip.com/releases/")
        maven("https://maven.fabricmc.net/")
        maven("https://maven.nucleoid.xyz/")
    }

    tasks.withType<JavaCompile> {
        options.encoding = "UTF-8"
        // Compile pour Java 21 quel que soit le JDK installé (comme le faisait Maven)
        options.release.set(21)
    }
}

// Jars Fabric : un projet par version de Minecraft (fabric/versions/<version>/gradle.properties),
// tous construits à partir du même code (fabric/src). Propriétés : minecraft_version, minecraft_dependency,
// fabric_api_version, placeholder_api_version.
subprojects {
    if (name.startsWith("fabric-")) {
        apply(plugin = "net.fabricmc.fabric-loom")
        apply(plugin = "com.gradleup.shadow")

        val minecraftVersion = project.property("minecraft_version") as String
        val minecraftDependency = project.property("minecraft_dependency") as String
        val fabricApiVersion = project.property("fabric_api_version") as String
        val placeholderApiVersion = project.property("placeholder_api_version") as String
        val loaderVersion = "0.20.1"
        val sharedDir = rootProject.file("fabric/src/main")

        // Code propre à certaines versions (fabric/compat/<nom>), ex : API des panneaux
        val compatDirs = (project.property("compat_dirs") as String).split(",").map { it.trim() }.filter { it.isNotEmpty() }
        extensions.configure<SourceSetContainer> {
            named("main") {
                java.srcDir(sharedDir.resolve("java"))
                compatDirs.forEach { java.srcDir(rootProject.file("fabric/compat/$it/java")) }
                resources.srcDir(sharedDir.resolve("resources"))
            }
        }

        // Minecraft 26.x demande Java 25 (le reste du projet vise Java 21)
        tasks.withType<JavaCompile> {
            options.release.set(25)
        }

        val shade: Configuration by configurations.creating

        dependencies {
            "minecraft"("com.mojang:minecraft:$minecraftVersion")
            "implementation"("net.fabricmc:fabric-loader:$loaderVersion")
            "implementation"("net.fabricmc.fabric-api:fabric-api:$fabricApiVersion")

            "implementation"(project(":common"))
            shade(project(":common"))
            "implementation"("org.yaml:snakeyaml:2.3")
            shade("org.yaml:snakeyaml:2.3")
            // Historique MySQL (Fabric ne fournit pas de driver)
            "implementation"("com.zaxxer:HikariCP:6.3.1") { exclude(group = "org.slf4j") }
            shade("com.zaxxer:HikariCP:6.3.1") { exclude(group = "org.slf4j") }
            "implementation"("com.mysql:mysql-connector-j:9.1.0") { exclude(group = "com.google.protobuf") }
            shade("com.mysql:mysql-connector-j:9.1.0") { exclude(group = "com.google.protobuf") }
            "implementation"("net.kyori:adventure-text-minimessage:4.24.0")
            shade("net.kyori:adventure-text-minimessage:4.24.0")
            "implementation"("net.kyori:adventure-text-serializer-legacy:4.24.0")
            shade("net.kyori:adventure-text-serializer-legacy:4.24.0")
            "implementation"("net.kyori:adventure-text-serializer-gson:4.24.0") {
                exclude(group = "com.google.code.gson") // fourni par Minecraft
            }
            shade("net.kyori:adventure-text-serializer-gson:4.24.0") {
                exclude(group = "com.google.code.gson")
            }
            "compileOnly"("org.jetbrains:annotations:26.0.2")
            // Text Placeholder API : optionnel, utilisé seulement s'il est installé
            "compileOnly"("eu.pb4:placeholder-api:$placeholderApiVersion")
        }

        tasks.named<ProcessResources>("processResources") {
            val props = mapOf("version" to project.version, "minecraft" to minecraftDependency, "loader" to loaderVersion)
            inputs.properties(props)
            filesMatching("fabric.mod.json") {
                expand(props)
            }
        }

        val loomJar = tasks.named<Jar>("jar")
        loomJar.configure {
            // Jar Loom intermédiaire (sans les librairies) : seul ClientDetectorExtra-Fabric est à utiliser
            archiveClassifier.set("dev")
        }

        tasks.named<ShadowJar>("shadowJar") {
            archiveBaseName.set("ClientDetectorExtra-Fabric-${project.projectDir.name}")
            archiveClassifier.set("")
            configurations = listOf(shade)
            from(loomJar.map { zipTree(it.archiveFile) })
            relocate("net.kyori", "santexfr.libs.kyori")
            exclude("META-INF/maven/**")
        }

        tasks.named("build") {
            dependsOn("shadowJar")
        }
    }
}

// Librairies utilisées par le code commun : même relocalisation sur toutes les plateformes, pour que les classes
// communes du jar universel (une seule copie) pointent vers les mêmes noms partout
val sharedRelocations = mapOf(
    "com.zaxxer.hikari" to "santexfr.libs.hikari",
    "org.yaml.snakeyaml" to "santexfr.libs.snakeyaml",
)
subprojects {
    plugins.withId("com.gradleup.shadow") {
        tasks.named<ShadowJar>("shadowJar") {
            sharedRelocations.forEach { (from, to) -> relocate(from, to) }
        }
    }
}

