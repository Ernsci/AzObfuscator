package studio.azstudio.azobfuscator.mapping;

public record RenamingOptions(
        boolean enabled,
        boolean classes,
        boolean methods,
        boolean fields,
        boolean packages
) {
    public static RenamingOptions disabled() {
        return new RenamingOptions(false, false, false, false, false);
    }
}
