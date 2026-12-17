// Logique partagée par toutes les plateformes : aucune dépendance à Paper, Velocity ou Fabric.
dependencies {
    compileOnly("org.jetbrains:annotations:26.0.2")
    compileOnly("com.zaxxer:HikariCP:6.3.1")
}

dependencies {
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testCompileOnly("org.jetbrains:annotations:26.0.2")
}

tasks.test {
    useJUnitPlatform()
}
