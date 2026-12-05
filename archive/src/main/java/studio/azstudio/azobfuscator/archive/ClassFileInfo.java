package studio.azstudio.azobfuscator.archive;

public record ClassFileInfo(int majorVersion, int minorVersion) {

    public static final int JAVA_21_MAJOR = 65;
    public static final int JAVA_25_MAJOR = 69;

    public static boolean isClassFile(String entryName, byte[] bytes) {
        if (entryName == null || !entryName.endsWith(".class") || bytes == null || bytes.length < 4) {
            return false;
        }
        return (bytes[0] & 0xFF) == 0xCA
                && (bytes[1] & 0xFF) == 0xFE
                && (bytes[2] & 0xFF) == 0xBA
                && (bytes[3] & 0xFF) == 0xBE;
    }

    public static ClassFileInfo read(byte[] bytes) {
        if (bytes == null || bytes.length < 8) {
            throw new IllegalArgumentException("Class file is too small to contain a version header");
        }
        int minor = ((bytes[4] & 0xFF) << 8) | (bytes[5] & 0xFF);
        int major = ((bytes[6] & 0xFF) << 8) | (bytes[7] & 0xFF);
        return new ClassFileInfo(major, minor);
    }

    public String javaVersionName() {
        if (majorVersion == 45) {
            return "Java 1.1";
        }
        if (majorVersion < 45) {
            return "Unknown (" + majorVersion + "." + minorVersion + ")";
        }
        int feature = majorVersion - 44;
        return "Java " + feature;
    }
}
