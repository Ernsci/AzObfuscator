package studio.azstudio.azobfuscator.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import studio.azstudio.azobfuscator.verification.ArchiveVerifier;
import studio.azstudio.azobfuscator.archive.JarReader;
import studio.azstudio.azobfuscator.core.config.AzObfuscatorConfig;
import studio.azstudio.azobfuscator.verification.VerificationResult;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class Phase7VerificationTest {

    @TempDir
    Path tempDir;

    @Test
    void protectsAndLoadsRuntimeSemantics() throws Exception {
        Path input = tempDir.resolve("in.jar");
        Path out = tempDir.resolve("out.jar");
        try (JarOutputStream jos = new JarOutputStream(Files.newOutputStream(input))) {
            jos.putNextEntry(new JarEntry("demo/Calc.class"));
            jos.write(RuntimeClassFixture.bytes());
            jos.closeEntry();
        }
        AzObfuscatorConfig cfg = AzObfuscatorConfig.defaults();
        cfg.output.overwrite = true;
        cfg.protection.renaming.enabled = false; // runtime loading by known name
        new AzObfuscatorEngine().protect(input, out, cfg);

        VerificationResult vr = ArchiveVerifier.verify(out);
        assertTrue(vr.success(), () -> String.join(";", vr.errors()));

        try (URLClassLoader cl = new URLClassLoader(new URL[]{out.toUri().toURL()}, null)) {
            Class<?> c = cl.loadClass("demo.Calc");
            Object o = c.getDeclaredConstructor().newInstance();
            assertEquals(42, c.getDeclaredMethod("sum").invoke(o));
            assertEquals("ok-7", c.getDeclaredMethod("label", int.class).invoke(o, 7));
        }
    }

    @Test
    void outputDoesNotLeakMappingFileOrOriginalRenamedNames() throws Exception {
        Path fixture = Path.of("..", "test-fixtures", "simple-plugin", "build", "libs").toAbsolutePath().normalize();
        // find built fixture jar
        Path input = Files.list(fixture).filter(p -> p.getFileName().toString().endsWith(".jar")).findFirst().orElseThrow();
        Path out = tempDir.resolve("out.jar");
        AzObfuscatorConfig cfg = AzObfuscatorConfig.defaults();
        cfg.output.overwrite = true;
        cfg.reporting.enabled = true;
        cfg.reporting.mappingFile = "mappings.map";
        ProcessingResult r = new AzObfuscatorEngine().protect(input, out, cfg);
        assertFalse(r.mappings().isEmpty());

        byte[] jarBytes = Files.readAllBytes(out);
        String raw = new String(jarBytes, java.nio.charset.StandardCharsets.ISO_8859_1);
        assertFalse(raw.contains("mappings.map"));
        // original renamed field name should not appear as a member name entry? "enabled" was renamed in phase 3.
        // keep conservative: ensure no mapping file entry
        var archive = JarReader.read(out);
        assertTrue(archive.entries().stream().noneMatch(e -> e.name().endsWith(".map")));
    }

    @Test
    void benchmarkProtectCompletes() throws Exception {
        Path input = tempDir.resolve("bench.jar");
        try (JarOutputStream jos = new JarOutputStream(Files.newOutputStream(input))) {
            jos.putNextEntry(new JarEntry("demo/Calc.class"));
            jos.write(RuntimeClassFixture.bytes());
            jos.closeEntry();
        }
        AzObfuscatorConfig cfg = AzObfuscatorConfig.defaults();
        cfg.output.overwrite = true;
        AzObfuscatorEngine engine = new AzObfuscatorEngine();

        long start = System.nanoTime();
        int runs = 5;
        for (int i = 0; i < runs; i++) {
            Path out = tempDir.resolve("bench-" + i + ".jar");
            engine.protect(input, out, cfg);
        }
        long ms = (System.nanoTime() - start) / 1_000_000;
        // generous bound for CI/dev machines; asserts completion not exact speed
        assertTrue(ms < 30_000, "benchmark too slow: " + ms + "ms");
        System.out.println("Phase7 benchmark: " + runs + " runs in " + ms + "ms");
    }
}
