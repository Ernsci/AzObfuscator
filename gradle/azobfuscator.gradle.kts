import java.io.File
import java.security.MessageDigest
import org.gradle.api.GradleException
import org.gradle.api.tasks.JavaExec
import org.gradle.jvm.tasks.Jar

val azobfDefaultHome = System.getenv("AZOBF_HOME")
    ?: "/home/eren/Desktop/work/personal/AzObfuscator"

fun resolveAzObfJar(): File {
    val explicit = (findProperty("azobf.jar") as? String)?.takeIf { it.isNotBlank() }
        ?: System.getenv("AZOBF_JAR")?.takeIf { it.isNotBlank() }
    if (explicit != null) {
        val f = file(explicit)
        if (!f.isFile) {
            throw GradleException("AzObfuscator JAR not found at: ${f.absolutePath}")
        }
        return f
    }
    val distDir = File(azobfDefaultHome, "dist")
    val candidate = distDir.listFiles { f -> f.isFile && f.name.endsWith("-all.jar") }
        ?.sortedByDescending { it.lastModified() }
        ?.firstOrNull()
    if (candidate != null) return candidate

    val fallback = File(azobfDefaultHome, "app/build/libs/app-0.1.0-SNAPSHOT-all.jar")
    if (fallback.isFile) return fallback

    throw GradleException(
        "AzObfuscator fat JAR not found in ${distDir.absolutePath}. " +
            "Build it with: cd $azobfDefaultHome && ./gradlew :app:dist --no-daemon"
    )
}

fun defaultExcludes(): List<String> = listOf(
    "org.bukkit.**",
    "io.papermc.**",
    "net.kyori.**",
    "**.libs.**",
    "org.bouncycastle.**",
    "com.mysql.**",
    "com.google.**",
    "org.sqlite.**",
    "org.xerial.**",
    "org.slf4j.**",
    "com.zaxxer.**",
    "org.apache.**",
    "io.netty.**",
    "com.github.retrooper.**",
    "org.geysermc.**"
)

fun sha256(file: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buf = ByteArray(8192)
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            md.update(buf, 0, read)
        }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}

val azObfuscate = tasks.register("azObfuscate") {
    group = "release"
    description = "Obfuscates and verifies the plugin JAR using AzObfuscator."

    val jarTaskProvider = tasks.findByName("shadowJar") ?: tasks.findByName("jar")
        ?: throw GradleException("No shadowJar or jar task found in project ${project.path}")
    dependsOn(jarTaskProvider)

    doLast {
        val jarTask = jarTaskProvider as Jar
        val inputJar = jarTask.archiveFile.get().asFile
        if (!inputJar.isFile) {
            throw GradleException("Input JAR not found: ${inputJar.absolutePath}")
        }

        val azobfJar = resolveAzObfJar()
        val workDir = layout.buildDirectory.dir("azobfuscator").get().asFile
        val outDir = layout.buildDirectory.dir("libs-obf").get().asFile
        workDir.mkdirs()
        outDir.mkdirs()

        val outputJar = (findProperty("azobf.out") as? String)?.takeIf { it.isNotBlank() }
            ?.let { file(it) }
            ?: File(outDir, inputJar.name)
        outputJar.parentFile?.mkdirs()

        val profile = (findProperty("azobf.profile") as? String)?.takeIf { it.isNotBlank() } ?: "auto"
        val level = (findProperty("azobf.level") as? String)?.takeIf { it.isNotBlank() } ?: "strong"
        val heap = (findProperty("azobf.heap") as? String)?.takeIf { it.isNotBlank() } ?: "2g"
        val shrinkEnabled = (findProperty("azobf.shrink") as? String)?.lowercase() != "false"
        val keepNatives = (findProperty("azobf.keepNatives") as? String)?.takeIf { it.isNotBlank() }

        val baseName = inputJar.nameWithoutExtension
        val mappingFile = File(workDir, "$baseName.map")
        val reportFile = File(workDir, "$baseName-report.json")

        val customConfigPath = (findProperty("azobf.config") as? String)?.takeIf { it.isNotBlank() }
            ?: file("azobfuscator.yml").takeIf { it.isFile }?.absolutePath

        val configFile = if (customConfigPath != null) {
            file(customConfigPath)
        } else {
            val includes = (findProperty("azobf.include") as? String)
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: emptyList()
            val extraExcludes = (findProperty("azobf.exclude") as? String)
                ?.split(",")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?: emptyList()
            val excludes = (defaultExcludes() + extraExcludes).distinct()

            val yaml = buildString {
                appendLine("profile:")
                appendLine("  platform: $profile")
                appendLine("  protection: $level")
                appendLine("dependencies:")
                appendLine("  default: preserve")
                if (includes.isNotEmpty()) {
                    appendLine("  include:")
                    includes.forEach { appendLine("    - \"$it\"") }
                }
                appendLine("  exclude:")
                excludes.forEach { appendLine("    - \"$it\"") }
                appendLine("output:")
                appendLine("  overwrite: true")
                appendLine("reporting:")
                appendLine("  enabled: true")
                appendLine("  mapping-file: \"${mappingFile.absolutePath}\"")
                appendLine("  report-file: \"${reportFile.absolutePath}\"")
            }
            File(workDir, "azobfuscator.yml").apply { writeText(yaml) }
        }

        val cpJars = configurations.findByName("compileClasspath")
            ?.files
            ?.filter { it.isFile && it.name.endsWith(".jar") }
            ?.sortedBy { it.name }
            ?: emptyList()

        val protectArgs = mutableListOf(
            "protect",
            "--overwrite",
            "--config=${configFile.absolutePath}",
            "--profile=$profile",
            "--level=$level",
            "-o=${outputJar.absolutePath}"
        )
        if (shrinkEnabled) {
            protectArgs.add("--shrink")
        }
        if (keepNatives != null) {
            protectArgs.add("--keep-natives=$keepNatives")
        }
        cpJars.forEach { protectArgs.add("-cp=${it.absolutePath}") }
        protectArgs.add(inputJar.absolutePath)

        val javaBin = File(System.getProperty("java.home"), "bin/java").absolutePath

        fun runJava(cmd: List<String>, label: String) {
            val exit = ProcessBuilder(cmd).inheritIO().start().waitFor()
            if (exit != 0) {
                throw GradleException("AzObfuscator $label failed with exit code $exit")
            }
        }

        runJava(listOf(javaBin, "-Xmx$heap", "-jar", azobfJar.absolutePath) + protectArgs, "protect")
        runJava(listOf(javaBin, "-Xmx1g", "-jar", azobfJar.absolutePath, "verify", outputJar.absolutePath), "verify")

        val centralJarsDir = File(System.getenv("AZOBF_JARS_DIR") ?: "/home/eren/Desktop/work/Minecraft-Plugins/jars")
        if (centralJarsDir.isDirectory) {
            val obfDest = File(centralJarsDir, "obfuscated/${inputJar.name}")
            val unobfDest = File(centralJarsDir, "unobfuscated/${inputJar.name}")
            obfDest.parentFile.mkdirs()
            unobfDest.parentFile.mkdirs()
            outputJar.copyTo(obfDest, overwrite = true)
            inputJar.copyTo(unobfDest, overwrite = true)
            logger.lifecycle("  Central obf   : ${obfDest.absolutePath}")
            logger.lifecycle("  Central unobf : ${unobfDest.absolutePath}")
        }

        logger.lifecycle("AzObfuscator release ready: ${outputJar.absolutePath}")
        logger.lifecycle("  SHA-256 : ${sha256(outputJar)}")
        logger.lifecycle("  Mappings: ${mappingFile.absolutePath}")
        logger.lifecycle("  Report  : ${reportFile.absolutePath}")
    }
}

tasks.register("releasePlugin") {
    group = "release"
    description = "Builds, obfuscates, and verifies the release plugin JAR."
    dependsOn(azObfuscate)
}
