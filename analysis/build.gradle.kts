plugins {
    `java-library`
}

dependencies {
    api(project(":archive"))
    implementation("org.ow2.asm:asm:9.8")
    implementation("org.ow2.asm:asm-tree:9.8")
    implementation("org.ow2.asm:asm-analysis:9.8")
    implementation("org.slf4j:slf4j-api:2.0.17")

    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testRuntimeOnly("org.slf4j:slf4j-simple:2.0.17")
}

evaluationDependsOn(":test-fixtures:simple-plugin")
evaluationDependsOn(":test-fixtures:reflection-plugin")
val simplePluginJar = project(":test-fixtures:simple-plugin").tasks.named<Jar>("jar")
val reflectionPluginJar = project(":test-fixtures:reflection-plugin").tasks.named<Jar>("jar")

tasks.test {
    dependsOn(simplePluginJar, reflectionPluginJar)
    systemProperty("simplePluginJar", simplePluginJar.flatMap { it.archiveFile }.get().asFile.absolutePath)
    systemProperty("reflectionPluginJar", reflectionPluginJar.flatMap { it.archiveFile }.get().asFile.absolutePath)
}
