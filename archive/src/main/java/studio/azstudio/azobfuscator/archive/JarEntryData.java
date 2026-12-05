package studio.azstudio.azobfuscator.archive;

import java.util.Arrays;
import java.util.Objects;

public final class JarEntryData {

    private final String name;
    private final byte[] bytes;
    private final boolean directory;
    private final long time;

    public JarEntryData(String name, byte[] bytes, boolean directory, long time) {
        this.name = Objects.requireNonNull(name, "name");
        this.bytes = bytes == null ? new byte[0] : Arrays.copyOf(bytes, bytes.length);
        this.directory = directory;
        this.time = time;
    }

    public String name() {
        return name;
    }

    public byte[] bytes() {
        return Arrays.copyOf(bytes, bytes.length);
    }

    public boolean directory() {
        return directory;
    }

    public long time() {
        return time;
    }

    public boolean isClassFile() {
        return !directory && ClassFileInfo.isClassFile(name, bytes);
    }

    public boolean isVersionedClassFile() {
        return isClassFile() && name.startsWith("META-INF/versions/");
    }

    public boolean isManifest() {
        return "META-INF/MANIFEST.MF".equalsIgnoreCase(name);
    }

    public boolean isSignatureFile() {
        if (directory || !name.startsWith("META-INF/")) {
            return false;
        }
        String upper = name.toUpperCase();
        return upper.endsWith(".SF")
                || upper.endsWith(".RSA")
                || upper.endsWith(".DSA")
                || upper.endsWith(".EC");
    }

    public boolean isSignatureBlock() {
        if (directory || !name.startsWith("META-INF/")) {
            return false;
        }
        String upper = name.toUpperCase();
        return upper.startsWith("META-INF/SIG-") || upper.endsWith(".RSA") || upper.endsWith(".DSA") || upper.endsWith(".EC");
    }
}
