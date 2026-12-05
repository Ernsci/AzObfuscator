package studio.azstudio.azobfuscator.analysis;

import java.util.Set;

public final class DependencyAnalyzer {
    private DependencyAnalyzer() {}

    private static final Set<String> SERVER_API_PREFIXES = Set.of(
            "org/bukkit/", "net/md_5/bungee/", "io/papermc/", "com/destroystokyo/paper/",
            "org/spigotmc/", "net/kyori/", "com/mojang/", "io/papermc/paper/"
    );

    public static void analyze(AnalysisResult result) {
        for (ClassAnalysis analysis : result.classes().values()) {
            for (String ref : analysis.referencedClasses()) {
                if (ref == null || ref.isBlank()) continue;
                if (result.isPluginClass(ref)) continue;
                result.externalReferencedClasses().add(ref);

                if (isServerApi(ref)) {
                    // server API reference only; caller class may still be own code.
                    continue;
                }
                if (isJdk(ref)) {
                    continue;
                }
                // Unknown/external/shaded dependency reference.
                analysis.classSymbol().mark(SafetyClassification.CAUTION, "References external/unknown class: " + ref);
            }
        }
    }

    public static boolean isServerApi(String internalName) {
        for (String prefix : SERVER_API_PREFIXES) {
            if (internalName.startsWith(prefix)) return true;
        }
        return false;
    }

    public static boolean isJdk(String internalName) {
        return internalName.startsWith("java/")
                || internalName.startsWith("javax/")
                || internalName.startsWith("jdk/")
                || internalName.startsWith("sun/")
                || internalName.startsWith("com/sun/");
    }
}
