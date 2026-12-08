package studio.azstudio.azobfuscator.archive;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class JarWriter {

    private JarWriter() {
    }

    public static void write(JarArchive archive, Path outputPath) throws IOException {
        write(archive, outputPath, java.util.zip.Deflater.DEFAULT_COMPRESSION);
    }

    public static void write(JarArchive archive, Path outputPath, int compressionLevel) throws IOException {
        if (archive == null) {
            throw new IllegalArgumentException("archive is required");
        }
        if (outputPath == null) {
            throw new IllegalArgumentException("outputPath is required");
        }
        Path parent = outputPath.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        Path temp = createTempFile(outputPath);
        try (OutputStream fileOut = new BufferedOutputStream(Files.newOutputStream(temp));
             ZipOutputStream zip = new ZipOutputStream(fileOut)) {
            if (compressionLevel >= 0 && compressionLevel <= 9) {
                zip.setLevel(compressionLevel);
            }
            Set<String> written = new HashSet<>();
            for (JarEntryData entry : archive.entries()) {
                if (entry.directory()) continue;
                String name = JarReader.validateEntryName(entry.name());
                if (!written.add(name)) {
                    throw new IOException("Duplicate JAR entry during write: " + name);
                }
                writeEntry(zip, entry, name);
            }
        } catch (IOException e) {
            Files.deleteIfExists(temp);
            throw e;
        }
        try {
            try {
                Files.move(temp, outputPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(temp, outputPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            Files.deleteIfExists(temp);
            throw e;
        }
    }

    private static void writeEntry(ZipOutputStream zip, JarEntryData entry, String name) throws IOException {
        String entryName = entry.directory() && !name.endsWith("/") ? name + "/" : name;
        ZipEntry zipEntry = new ZipEntry(entryName);
        if (entry.time() >= 0) {
            zipEntry.setTime(entry.time());
        }

        byte[] bytes = entry.directory() ? new byte[0] : entry.bytes();
        if (entry.directory()) {
            zip.putNextEntry(zipEntry);
            zip.closeEntry();
            return;
        }

        if (isManifest(name)) {
            // Keep manifest uncompressed/stored is not required; normal deflated is fine.
        }
        zipEntry.setMethod(ZipEntry.DEFLATED);
        zipEntry.setSize(bytes.length);
        CRC32 crc = new CRC32();
        crc.update(bytes);
        zipEntry.setCrc(crc.getValue());
        zip.putNextEntry(zipEntry);
        zip.write(bytes);
        zip.closeEntry();
    }

    private static boolean isManifest(String name) {
        return JarFile.MANIFEST_NAME.equalsIgnoreCase(name);
    }

    private static Path createTempFile(Path outputPath) throws IOException {
        Path parent = outputPath.toAbsolutePath().getParent();
        if (parent == null) {
            throw new IOException("Output path has no parent: " + outputPath);
        }
        return Files.createTempFile(parent, outputPath.getFileName().toString(), ".tmp");
    }
}
