package studio.azstudio.azobfuscator.archive;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class ArchiveProcessingTest {

    @TempDir
    Path tempDir;

    @Test
    void readsSimplePluginFixture() throws Exception {
        Path fixture = fixturePath();
        JarArchive archive = JarReader.read(fixture);
        ArchiveSummary summary = ArchiveInspector.inspect(archive);

        assertTrue(archive.contains("plugin.yml"));
        assertTrue(archive.contains("config.yml"));
        assertTrue(archive.contains("com/example/simpleplugin/SimplePlugin.class"));
        assertEquals("com.example.simpleplugin.SimplePlugin", summary.mainClass());
        assertTrue(summary.classFiles() >= 1);
        assertTrue(summary.javaVersions().contains("Java 21"));
        assertEquals("bukkit", ArchiveInspector.detectPlatform(summary));
    }

    @Test
    void copiesJarAndPreservesResourcesAndManifest() throws Exception {
        Path fixture = fixturePath();
        JarArchive archive = JarReader.read(fixture);
        Path out = tempDir.resolve("out.jar");
        JarWriter.write(archive, out);

        JarArchive written = JarReader.read(out);
        long archiveFiles = archive.entries().stream().filter(e -> !e.directory()).count();
        long writtenFiles = written.entries().stream().filter(e -> !e.directory()).count();
        assertEquals(archiveFiles, writtenFiles);
        assertTrue(written.entries().stream().noneMatch(JarEntryData::directory));
        assertArrayEquals(archive.get("plugin.yml").orElseThrow().bytes(), written.get("plugin.yml").orElseThrow().bytes());
        assertArrayEquals(archive.get("config.yml").orElseThrow().bytes(), written.get("config.yml").orElseThrow().bytes());
        assertArrayEquals(archive.get("com/example/simpleplugin/SimplePlugin.class").orElseThrow().bytes(),
                written.get("com/example/simpleplugin/SimplePlugin.class").orElseThrow().bytes());

        Manifest manifest = new Manifest(new ByteArrayInputStream(written.get("META-INF/MANIFEST.MF").orElseThrow().bytes()));
        assertNotNull(manifest.getMainAttributes().getValue(Attributes.Name.MANIFEST_VERSION));
    }

    @Test
    void detectsClassFileVersion() {
        byte[] bytes = new byte[8];
        bytes[0] = (byte) 0xCA;
        bytes[1] = (byte) 0xFE;
        bytes[2] = (byte) 0xBA;
        bytes[3] = (byte) 0xBE;
        bytes[6] = 0x00;
        bytes[7] = 65; // Java 21

        assertTrue(ClassFileInfo.isClassFile("A.class", bytes));
        ClassFileInfo info = ClassFileInfo.read(bytes);
        assertEquals(65, info.majorVersion());
        assertEquals("Java 21", info.javaVersionName());
    }

    @Test
    void rejectsDuplicateEntries() {
        assertThrows(IllegalArgumentException.class, () -> new JarArchive(List.of(
                new JarEntryData("a.txt", "one".getBytes(), false, 0L),
                new JarEntryData("a.txt", "two".getBytes(), false, 0L)
        )));

        // Reader path: a jar containing a normal entry is readable; duplicate detection
        // is enforced in JarArchive construction used by the reader.
        // (ZipOutputStream cannot create duplicate-name entries to test the raw case.)
    }

    @Test
    void rejectsZipSlip() throws Exception {
        Path jar = tempDir.resolve("slip.jar");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar))) {
            writeEntry(zip, "../evil.txt", "bad".getBytes());
        }
        assertThrows(IOException.class, () -> JarReader.read(jar));
    }

    @Test
    void sanitizesSignedManifestAndRemovesSignatureFiles() throws Exception {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        Attributes attrs = new Attributes();
        attrs.putValue("SHA-256-Digest", "abc=");
        manifest.getEntries().put("com/example/simpleplugin/SimplePlugin.class", attrs);
        ByteArrayOutputStream manifestBytes = new ByteArrayOutputStream();
        manifest.write(manifestBytes);

        JarArchive archive = new JarArchive(List.of(
                new JarEntryData("META-INF/MANIFEST.MF", manifestBytes.toByteArray(), false, 0L),
                new JarEntryData("META-INF/CERT.SF", "sig".getBytes(), false, 0L),
                new JarEntryData("META-INF/CERT.RSA", new byte[]{1, 2, 3}, false, 0L),
                new JarEntryData("plugin.yml", "name: SimplePlugin\nmain: com.example.simpleplugin.SimplePlugin\n".getBytes(), false, 0L)
        ));

        assertTrue(SignatureHandler.isSigned(archive));
        JarArchive sanitized = SignatureHandler.apply(archive, SignatureMode.REMOVE);
        assertFalse(sanitized.get("META-INF/CERT.SF").isPresent());
        assertFalse(sanitized.get("META-INF/CERT.RSA").isPresent());

        Manifest sanitizedManifest = SignatureHandler.readManifest(sanitized.get("META-INF/MANIFEST.MF").orElseThrow());
        assertTrue(sanitizedManifest.getEntries().isEmpty());
    }

    @Test
    void preserveModeRejectsSignedJars() {
        JarArchive archive = new JarArchive(List.of(
                new JarEntryData("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\n\n".getBytes(), false, 0L),
                new JarEntryData("META-INF/CERT.SF", "sig".getBytes(), false, 0L)
        ));
        assertThrows(IOException.class, () -> SignatureHandler.apply(archive, SignatureMode.PRESERVE));
    }

    private static Path fixturePath() {
        String value = System.getProperty("simplePluginJar");
        assertNotNull(value, "simplePluginJar system property is required");
        Path path = Path.of(value);
        assertTrue(Files.exists(path), "fixture jar does not exist: " + path);
        return path;
    }

    private static void writeEntry(ZipOutputStream zip, String name, byte[] bytes) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        zip.putNextEntry(entry);
        zip.write(bytes);
        zip.closeEntry();
    }
}
