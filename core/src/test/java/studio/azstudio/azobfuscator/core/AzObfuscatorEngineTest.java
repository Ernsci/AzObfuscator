package studio.azstudio.azobfuscator.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarReader;
import studio.azstudio.azobfuscator.core.config.AzObfuscatorConfig;
import studio.azstudio.azobfuscator.core.config.ConfigManager;
import studio.azstudio.azobfuscator.verification.ArchiveVerifier;
import studio.azstudio.azobfuscator.verification.VerificationResult;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class AzObfuscatorEngineTest {

    @TempDir
    Path tempDir;

    @Test
    void analyzeReadsFixtureMetadata() throws Exception {
        Path fixture = fixturePath();
        AzObfuscatorEngine engine = new AzObfuscatorEngine();

        ProcessingResult result = engine.analyze(fixture, AzObfuscatorConfig.defaults());

        assertEquals("bukkit", result.platform());
        assertEquals("Java 21", result.summary().javaVersions().iterator().next());
        assertTrue(result.summary().classFiles() >= 1);
        assertEquals("com.example.simpleplugin.SimplePlugin", result.summary().mainClass());
    }

    @Test
    void protectProducesVerifiedOutputJar() throws Exception {
        Path fixture = fixturePath();
        Path output = tempDir.resolve("simple-plugin-protected.jar");
        AzObfuscatorEngine engine = new AzObfuscatorEngine();

        ProcessingResult result = engine.protect(fixture, output, AzObfuscatorConfig.defaults());

        assertTrue(Files.exists(output));
        assertNotNull(result.outputPath());
        assertEquals(output.toAbsolutePath().normalize(), result.outputPath());

        VerificationResult verification = ArchiveVerifier.verify(output);
        assertTrue(verification.success(), () -> String.join("; ", verification.errors()));

        JarArchive in = JarReader.read(fixture);
        JarArchive out = JarReader.read(output);
        assertArrayEquals(in.get("plugin.yml").orElseThrow().bytes(), out.get("plugin.yml").orElseThrow().bytes());
        assertArrayEquals(in.get("config.yml").orElseThrow().bytes(), out.get("config.yml").orElseThrow().bytes());
        assertTrue(out.contains("com/example/simpleplugin/SimplePlugin.class"));
    }

    @Test
    void protectRefusesToOverwriteWithoutConfig() throws Exception {
        Path fixture = fixturePath();
        Path output = tempDir.resolve("out.jar");
        Files.writeString(output, "existing");

        AzObfuscatorEngine engine = new AzObfuscatorEngine();
        assertThrows(Exception.class, () -> engine.protect(fixture, output, AzObfuscatorConfig.defaults()));
    }

    @Test
    void configLoadsAndRejectsUnknownKeys() throws Exception {
        Path config = tempDir.resolve("config.yml");
        Files.writeString(config, "profile:\n  platform: paper\n  protection: balanced\n");

        ConfigManager manager = new ConfigManager();
        AzObfuscatorConfig loaded = manager.load(config);
        assertEquals("paper", loaded.profile.platform);

        Path bad = tempDir.resolve("bad.yml");
        Files.writeString(bad, "unknownThing: true\n");
        assertThrows(Exception.class, () -> manager.load(bad));
    }

    private static Path fixturePath() {
        String value = System.getProperty("simplePluginJar");
        assertNotNull(value, "simplePluginJar system property is required");
        Path path = Path.of(value);
        assertTrue(Files.exists(path), "fixture jar does not exist: " + path);
        return path;
    }
}
