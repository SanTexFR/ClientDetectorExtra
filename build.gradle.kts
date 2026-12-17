// Le projet racine ne produit aucun jar : les jars à utiliser sont dans paper/build/libs et universal/build/libs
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

// Librairies utilisées par le code commun : même relocalisation sur toutes les plateformes, pour que les classes
// communes du jar universel (une seule copie) pointent vers les mêmes noms partout
val sharedRelocations = mapOf(
    "com.zaxxer.hikari" to "santexfr.libs.hikari",
    "org.yaml.snakeyaml" to "santexfr.libs.snakeyaml",
)
subprojects {
    plugins.withId("com.gradleup.shadow") {
        tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
            sharedRelocations.forEach { (from, to) -> relocate(from, to) }
        }
    }
}

