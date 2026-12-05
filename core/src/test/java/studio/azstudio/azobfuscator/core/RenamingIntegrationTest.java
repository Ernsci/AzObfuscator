package studio.azstudio.azobfuscator.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarReader;
import studio.azstudio.azobfuscator.core.config.AzObfuscatorConfig;
import studio.azstudio.azobfuscator.verification.ArchiveVerifier;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class RenamingIntegrationTest {

    @TempDir
    Path tempDir;

    @Test
    void renamesSafeSymbolsAndPreservesMainClass() throws Exception {
        Path fixture = fixturePath();
        Path out = tempDir.resolve("out.jar");
        AzObfuscatorConfig config = AzObfuscatorConfig.defaults();
        config.output.overwrite = true;
        config.reporting.enabled = true;
        config.reporting.mappingFile = "mappings.map";

        ProcessingResult result = new AzObfuscatorEngine().protect(fixture, out, config);

        assertTrue(Files.exists(out));
        assertTrue(ArchiveVerifier.verify(out).success());
        assertNotNull(result.mappings());
        assertFalse(result.mappings().isEmpty(), "expected some mappings");

        JarArchive output = JarReader.read(out);
        // main class preserved
        assertTrue(output.contains("com/example/simpleplugin/SimplePlugin.class"));
        // plugin.yml main preserved
        String pluginYml = new String(output.get("plugin.yml").orElseThrow().bytes());
        assertTrue(pluginYml.contains("com.example.simpleplugin.SimplePlugin"));

        // mapping file exported
        Path mappings = out.getParent().resolve("mappings.map");
        assertTrue(Files.exists(mappings));
        String mapText = Files.readString(mappings);
        assertTrue(mapText.contains("CLASS\t") || mapText.contains("METHOD\t") || mapText.contains("FIELD\t"));
    }

    @Test
    void disabledRenamingProducesNoMappings() throws Exception {
        Path fixture = fixturePath();
        Path out = tempDir.resolve("out.jar");
        AzObfuscatorConfig config = AzObfuscatorConfig.defaults();
        config.output.overwrite = true;
        config.protection.renaming.enabled = false;

        ProcessingResult result = new AzObfuscatorEngine().protect(fixture, out, config);

        assertNotNull(result.mappings());
        assertTrue(result.mappings().isEmpty());
        JarArchive output = JarReader.read(out);
        assertTrue(output.contains("com/example/simpleplugin/SimplePlugin.class"));
    }

    private static Path fixturePath() {
        String value = System.getProperty("simplePluginJar");
        assertNotNull(value, "simplePluginJar system property is required");
        Path path = Path.of(value);
        assertTrue(Files.exists(path), "fixture jar does not exist: " + path);
        return path;
    }
}
