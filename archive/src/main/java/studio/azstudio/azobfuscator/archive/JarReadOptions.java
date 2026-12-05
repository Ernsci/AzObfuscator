package studio.azstudio.azobfuscator.archive;

public record JarReadOptions(int maxEntries, long maxEntryBytes, long maxTotalBytes) {

    public static JarReadOptions defaults() {
        return new JarReadOptions(50_000, 64L * 1024L * 1024L, 512L * 1024L * 1024L);
    }

    public JarReadOptions {
        if (maxEntries <= 0) {
            throw new IllegalArgumentException("maxEntries must be positive");
        }
        if (maxEntryBytes <= 0) {
            throw new IllegalArgumentException("maxEntryBytes must be positive");
        }
        if (maxTotalBytes <= 0) {
            throw new IllegalArgumentException("maxTotalBytes must be positive");
        }
    }
}
