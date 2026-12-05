plugins {
    `java-library`
}

dependencies {
    testImplementation("org.ow2.asm:asm-tree:9.8")
    api(project(":archive"))
    api(project(":analysis"))
    api(project(":mapping"))
    api(project(":protection"))
    api(project(":verification"))
    implementation("com.fasterxml.jackson.dataformat:jackson-dataformat-yaml:2.18.3")
    implementation("com.fasterxml.jackson.core:jackson-databind:2.18.3")
    implementation("org.slf4j:slf4j-api:2.0.17")

    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testRuntimeOnly("org.slf4j:slf4j-simple:2.0.17")
}

evaluationDependsOn(":test-fixtures:simple-plugin")
val simplePluginJar = project(":test-fixtures:simple-plugin").tasks.named<Jar>("jar")

tasks.test {
    dependsOn(simplePluginJar)
    systemProperty("simplePluginJar", simplePluginJar.flatMap { it.archiveFile }.get().asFile.absolutePath)
}
