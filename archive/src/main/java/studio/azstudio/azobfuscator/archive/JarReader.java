package studio.azstudio.azobfuscator.archive;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class JarReader {

    private JarReader() {
    }

    public static JarArchive read(Path path) throws IOException {
        return read(path, JarReadOptions.defaults());
    }

    public static JarArchive read(Path path, JarReadOptions options) throws IOException {
        if (path == null) {
            throw new IllegalArgumentException("Input path is required");
        }
        if (!Files.exists(path)) {
            throw new IOException("Input JAR does not exist: " + path);
        }
        if (!Files.isRegularFile(path)) {
            throw new IOException("Input JAR is not a regular file: " + path);
        }
        long size = Files.size(path);
        if (size <= 0) {
            throw new IOException("Input JAR is empty: " + path);
        }
        try (InputStream in = new BufferedInputStream(Files.newInputStream(path));
             ZipInputStream zip = new ZipInputStream(in)) {
            return read(zip, options, path.toString());
        }
    }

    static JarArchive read(ZipInputStream zip, JarReadOptions options, String sourceName) throws IOException {
        List<JarEntryData> entries = new ArrayList<>();
        Set<String> names = new HashSet<>();
        long totalBytes = 0;
        ZipEntry entry;
        while ((entry = zip.getNextEntry()) != null) {
            String name = validateEntryName(entry.getName());
            if (!names.add(name)) {
                throw new IOException("Duplicate JAR entry: " + name);
            }
            if (entries.size() >= options.maxEntries()) {
                throw new IOException("JAR entry limit exceeded (" + options.maxEntries() + "): " + sourceName);
            }

            byte[] bytes;
            if (entry.isDirectory()) {
                bytes = new byte[0];
            } else {
                bytes = readEntryBytes(zip, name, options);
                totalBytes += bytes.length;
                if (totalBytes > options.maxTotalBytes()) {
                    throw new IOException("JAR uncompressed size limit exceeded (" + options.maxTotalBytes() + " bytes): " + sourceName);
                }
            }
            entries.add(new JarEntryData(name, bytes, entry.isDirectory(), entry.getTime()));
            zip.closeEntry();
        }

        if (entries.isEmpty()) {
            throw new IOException("Input JAR contains no entries: " + sourceName);
        }
        return new JarArchive(entries);
    }

    private static byte[] readEntryBytes(ZipInputStream zip, String name, JarReadOptions options) throws IOException {
        byte[] buffer = new byte[8192];
        long total = 0;
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int read;
        while ((read = zip.read(buffer)) != -1) {
            total += read;
            if (total > options.maxEntryBytes()) {
                throw new IOException("JAR entry exceeds size limit (" + options.maxEntryBytes() + " bytes): " + name);
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    public static String validateEntryName(String name) throws IOException {
        if (name == null || name.isBlank()) {
            throw new IOException("JAR entry has an empty name");
        }
        if (name.startsWith("/") || name.startsWith("\\") ) {
            throw new IOException("JAR entry has an absolute path: " + name);
        }
        if (name.contains("\\")) {
            throw new IOException("JAR entry contains backslash path separator: " + name);
        }
        if (name.indexOf('\0') >= 0) {
            throw new IOException("JAR entry contains NUL byte: " + name);
        }

        String normalized = name.replace('\\', '/');
        String[] parts = normalized.split("/");
        List<String> stack = new ArrayList<>();
        for (String part : parts) {
            if (part.isEmpty() || ".".equals(part)) {
                continue;
            }
            if ("..".equals(part)) {
                throw new IOException("JAR entry attempts path traversal: " + name);
            }
            stack.add(part);
        }
        if (stack.isEmpty()) {
            throw new IOException("JAR entry resolves to an empty path: " + name);
        }

        // Reject Windows drive-like prefixes / suspicious colon usage.
        String first = stack.get(0);
        if (first.contains(":")) {
            throw new IOException("JAR entry contains invalid path segment: " + name);
        }
        String lower = name.toLowerCase(Locale.ROOT);
        if (lower.startsWith("meta-inf/../") || lower.contains("/../") || lower.endsWith("/..")) {
            throw new IOException("JAR entry attempts path traversal: " + name);
        }
        return name;
    }
}
