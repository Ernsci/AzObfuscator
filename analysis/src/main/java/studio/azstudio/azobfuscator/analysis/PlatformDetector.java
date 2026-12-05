package studio.azstudio.azobfuscator.analysis;

import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarEntryData;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

public final class PlatformDetector {
    private PlatformDetector() {}

    public static void detect(JarArchive archive, AnalysisResult result) {
        boolean hasPluginYml = archive.contains("plugin.yml");
        boolean hasPaperPluginYml = archive.contains("paper-plugin.yml");

        String pluginYml = archive.get("plugin.yml").map(e -> new String(e.bytes(), StandardCharsets.UTF_8)).orElse("");
        String paperYml = archive.get("paper-plugin.yml").map(e -> new String(e.bytes(), StandardCharsets.UTF_8)).orElse("");
        String main = firstMain(pluginYml, paperYml);
        result.setPluginMainClass(main);

        String lower = pluginYml.toLowerCase(Locale.ROOT);
        boolean foliaApi = containsAny(lower, "folia-supported: true", "folia-supported:true")
                || hasReference(result, "io/papermc/paper/threadedregions/");
        boolean purpurApi = hasReference(result, "org/purpurmc/purpur/") || containsAny(lower, "purpur");
        boolean pufferfishApi = hasReference(result, "gg/pufferfish/pufferfish/") || containsAny(lower, "pufferfish");
        boolean leavesApi = hasReference(result, "top/leavesmc/leaves/") || containsAny(lower, "leavesmc", "leaves-api");
        boolean paperApi = hasPaperPluginYml || hasReference(result, "io/papermc/paper/") || hasReference(result, "com/destroystokyo/paper/");
        boolean spigotApi = hasReference(result, "org/spigotmc/") || containsAny(lower, "spigot");
        boolean bukkitApi = hasPluginYml || hasReference(result, "org/bukkit/") || spigotApi;

        String platform;
        if (foliaApi && (paperApi || hasPaperPluginYml || bukkitApi)) {
            platform = "folia";
        } else if (purpurApi) {
            platform = "purpur";
        } else if (pufferfishApi) {
            platform = "pufferfish";
        } else if (leavesApi) {
            platform = "leaves";
        } else if (hasPaperPluginYml || paperApi) {
            platform = "paper";
        } else if (spigotApi) {
            platform = "spigot";
        } else if (bukkitApi) {
            platform = "bukkit";
        } else {
            platform = "unknown";
        }

        result.setDetectedPlatform(platform);

        if ("unknown".equals(platform)) {
            result.addWarning("Minecraft platform could not be confidently detected; conservative preservation rules will be used.");
        }
        if (hasPluginYml && hasPaperPluginYml) {
            result.addWarning("Both plugin.yml and paper-plugin.yml are present; using conservative platform handling.");
        }
    }

    private static boolean hasReference(AnalysisResult result, String prefix) {
        for (ClassAnalysis analysis : result.classes().values()) {
            if (analysis.internalName().startsWith(prefix)) return true;
            for (String ref : analysis.referencedClasses()) {
                if (ref.startsWith(prefix)) return true;
            }
        }
        return false;
    }

    private static boolean containsAny(String haystack, String... needles) {
        for (String needle : needles) {
            if (haystack.contains(needle)) return true;
        }
        return false;
    }

    private static String firstMain(String pluginYml, String paperYml) {
        String main = extractMain(paperYml);
        if (main != null) return main;
        return extractMain(pluginYml);
    }

    private static String extractMain(String yaml) {
        if (yaml == null) return null;
        for (String raw : yaml.split("\\R")) {
            String line = raw.trim();
            if (line.startsWith("main:")) {
                String v = line.substring("main:".length()).trim();
                if ((v.startsWith("\"") && v.endsWith("\"")) || (v.startsWith("'") && v.endsWith("'"))) {
                    v = v.substring(1, v.length() - 1);
                }
                return v.isEmpty() ? null : v.replace('.', '/');
            }
        }
        return null;
    }
}
