plugins {
    application
}

dependencies {
    implementation(project(":core"))
    implementation("info.picocli:picocli:4.7.7")
    annotationProcessor("info.picocli:picocli-codegen:4.7.7")
    implementation("org.slf4j:slf4j-api:2.0.17")
    runtimeOnly("org.slf4j:slf4j-simple:2.0.17")

    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

application {
    mainClass.set("studio.azstudio.azobfuscator.app.AzObfuscatorCli")
}

tasks.jar {
    manifest {
        attributes(
            "Implementation-Title" to "AzObfuscator",
            "Implementation-Version" to project.version,
            "Main-Class" to application.mainClass.get()
        )
    }
}

tasks.register<Jar>("fatJar") {
    group = "build"
    description = "Assembles a standalone executable JAR with dependencies."
    archiveBaseName.set("azobfuscator")
    archiveClassifier.set("all")
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest {
        attributes(
            "Implementation-Title" to "AzObfuscator",
            "Implementation-Version" to project.version,
            "Main-Class" to application.mainClass.get()
        )
    }
    from(sourceSets.main.get().output)
    dependsOn(configurations.runtimeClasspath)
    from({
        configurations.runtimeClasspath.get().filter { it.name.endsWith(".jar") }.map { zipTree(it) }
    })
}

tasks.register<Copy>("dist") {
    group = "distribution"
    description = "Copies the standalone AzObfuscator JAR to dist/."
    dependsOn("fatJar")
    from(tasks.named("fatJar"))
    into(layout.projectDirectory.dir("../dist"))
}

tasks.named("build") {
    dependsOn("fatJar")
}
