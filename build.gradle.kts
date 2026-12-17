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
    }

    tasks.withType<JavaCompile> {
        options.encoding = "UTF-8"
        // Compile pour Java 21 quel que soit le JDK installé (comme le faisait Maven)
        options.release.set(21)
    }
}
