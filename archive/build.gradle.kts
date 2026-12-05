plugins {
    `java-library`
}

dependencies {
    api("org.ow2.asm:asm:9.8")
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
