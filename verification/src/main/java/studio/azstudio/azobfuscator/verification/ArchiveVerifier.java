package studio.azstudio.azobfuscator.verification;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import studio.azstudio.azobfuscator.archive.ClassFileInfo;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarEntryData;
import studio.azstudio.azobfuscator.archive.JarReader;
import studio.azstudio.azobfuscator.archive.SignatureHandler;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.jar.Manifest;

public final class ArchiveVerifier {

    private ArchiveVerifier() {
    }

    public static VerificationResult verify(Path jarPath) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        try {
            JarArchive archive = JarReader.read(jarPath);
            verifyArchive(archive, errors, warnings);
        } catch (Exception e) {
            errors.add("Archive could not be read: " + e.getMessage());
        }
        return new VerificationResult(errors, warnings);
    }

    public static VerificationResult verify(JarArchive archive) {
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        verifyArchive(archive, errors, warnings);
        return new VerificationResult(errors, warnings);
    }

    private static void verifyArchive(JarArchive archive, List<String> errors, List<String> warnings) {
        Set<String> names = new HashSet<>();
        boolean hasManifest = false;
        for (JarEntryData entry : archive.entries()) {
            if (!names.add(entry.name())) {
                errors.add("Duplicate entry: " + entry.name());
            }
            try {
                JarReader.validateEntryName(entry.name());
            } catch (IOException e) {
                errors.add("Invalid entry name: " + entry.name() + " (" + e.getMessage() + ")");
            }

            if (entry.isManifest()) {
                hasManifest = true;
                try (ByteArrayInputStream in = new ByteArrayInputStream(entry.bytes())) {
                    new Manifest(in);
                } catch (Exception e) {
                    errors.add("Invalid manifest: " + e.getMessage());
                }
            }

            if (entry.isClassFile()) {
                try {
                    ClassFileInfo info = ClassFileInfo.read(entry.bytes());
                    if (info.majorVersion() < 45) {
                        errors.add("Unsupported class file version in " + entry.name() + ": " + info.majorVersion());
                    }
                    ClassReader reader = new ClassReader(entry.bytes());
                    ClassNode node = new ClassNode();
                    reader.accept(node, 0);
                    String expected = entry.name().endsWith(".class") ? entry.name().substring(0, entry.name().length() - 6) : entry.name();
                    if (node.name == null || node.name.isBlank()) {
                        errors.add("Class has empty internal name: " + entry.name());
                    } else if (!node.name.equals(expected) && !entry.name().startsWith("META-INF/versions/")) {
                        errors.add("Class entry/name mismatch: entry=" + entry.name() + " class=" + node.name);
                    }
                    if (node.version != info.majorVersion()) {
                        errors.add("Class version mismatch in " + entry.name());
                    }
                } catch (Exception e) {
                    errors.add("Invalid class file " + entry.name() + ": " + e.getMessage());
                }
            }
        }

        if (!hasManifest) {
            warnings.add("No META-INF/MANIFEST.MF entry found.");
        }

        // Sanity check: if no signature files remain, manifest shouldn't contain per-entry digests.
        boolean hasSignatureFiles = archive.entries().stream().anyMatch(JarEntryData::isSignatureFile);
        if (!hasSignatureFiles) {
            archive.get("META-INF/MANIFEST.MF").ifPresent(manifestEntry -> {
                try {
                    Manifest manifest = SignatureHandler.readManifest(manifestEntry);
                    boolean hasDigest = manifest.getEntries().values().stream().anyMatch(attrs ->
                            attrs.keySet().stream().anyMatch(k -> k.toString().toUpperCase().endsWith("-DIGEST")));
                    if (hasDigest) {
                        errors.add("Manifest contains digest attributes but no signature files are present.");
                    }
                } catch (Exception e) {
                    errors.add("Manifest could not be inspected: " + e.getMessage());
                }
            });
        }
    }
}
