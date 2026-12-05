package studio.azstudio.azobfuscator.archive;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.Manifest;

public final class SignatureHandler {

    private SignatureHandler() {
    }

    public static boolean isSigned(JarArchive archive) {
        for (JarEntryData entry : archive.entries()) {
            if (entry.isSignatureFile()) {
                return true;
            }
            if (entry.isManifest()) {
                Manifest manifest = readManifest(entry);
                if (manifestHasSignatureAttributes(manifest)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static JarArchive apply(JarArchive archive, SignatureMode mode) throws IOException {
        boolean signed = isSigned(archive);
        if (mode == SignatureMode.PRESERVE) {
            if (signed) {
                throw new IOException("Input JAR is signed. Preserving original signatures is not supported for rebuilt output; "
                        + "set signature mode to remove or provide an unsigned input JAR.");
            }
            return archive;
        }

        List<JarEntryData> sanitized = new ArrayList<>();
        for (JarEntryData entry : archive.entries()) {
            if (entry.isSignatureFile()) {
                continue;
            }
            if (entry.isManifest()) {
                sanitized.add(new JarEntryData(entry.name(), sanitizeManifest(entry.bytes()), false, entry.time()));
                continue;
            }
            sanitized.add(entry);
        }
        return new JarArchive(sanitized);
    }

    public static Manifest readManifest(JarEntryData manifestEntry) {
        try (ByteArrayInputStream in = new ByteArrayInputStream(manifestEntry.bytes())) {
            return new Manifest(in);
        } catch (IOException e) {
            throw new IllegalArgumentException("Invalid manifest: " + manifestEntry.name(), e);
        }
    }

    public static byte[] sanitizeManifest(byte[] manifestBytes) throws IOException {
        Manifest manifest;
        try (ByteArrayInputStream in = new ByteArrayInputStream(manifestBytes)) {
            manifest = new Manifest(in);
        }

        sanitizeAttributes(manifest.getMainAttributes());
        Set<String> names = new LinkedHashSet<>(manifest.getEntries().keySet());
        for (String name : names) {
            Attributes attrs = manifest.getAttributes(name);
            sanitizeAttributes(attrs);
            if (isEmptyAttributes(attrs)) {
                manifest.getEntries().remove(name);
            }
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        manifest.write(out);
        return out.toByteArray();
    }

    private static boolean manifestHasSignatureAttributes(Manifest manifest) {
        if (hasSignatureAttributes(manifest.getMainAttributes())) {
            return true;
        }
        for (Attributes attrs : manifest.getEntries().values()) {
            if (hasSignatureAttributes(attrs)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasSignatureAttributes(Attributes attributes) {
        if (attributes == null) {
            return false;
        }
        for (Object key : attributes.keySet()) {
            String name = key.toString();
            if (isSignatureAttribute(name)) {
                return true;
            }
        }
        return false;
    }

    private static void sanitizeAttributes(Attributes attributes) {
        if (attributes == null) {
            return;
        }
        List<Object> toRemove = new ArrayList<>();
        for (Object key : attributes.keySet()) {
            String name = key.toString();
            if (isSignatureAttribute(name)) {
                toRemove.add(key);
            }
        }
        for (Object key : toRemove) {
            attributes.remove(key);
        }
    }

    private static boolean isSignatureAttribute(String attributeName) {
        String upper = attributeName.toUpperCase(Locale.ROOT);
        return upper.endsWith("-DIGEST") || upper.endsWith("-DIGEST-MANIFEST") || "MAGIC".equals(upper);
    }

    private static boolean isEmptyAttributes(Attributes attributes) {
        if (attributes == null) {
            return true;
        }
        for (Object key : attributes.keySet()) {
            Object value = attributes.get(key);
            if (value != null && !value.toString().isBlank()) {
                return false;
            }
        }
        return true;
    }
}
