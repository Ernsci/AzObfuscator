package studio.azstudio.azobfuscator.archive;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

public final class ArchiveInspector {

    private ArchiveInspector() {
    }

    public static ArchiveSummary inspect(JarArchive archive) {
        Set<String> javaVersions = new LinkedHashSet<>();
        int classes = 0;
        int resources = 0;
        for (JarEntryData entry : archive.entries()) {
            if (entry.isClassFile()) {
                classes++;
                try {
                    javaVersions.add(ClassFileInfo.read(entry.bytes()).javaVersionName());
                } catch (Exception ignored) {
                    javaVersions.add("Unknown");
                }
            } else if (!entry.directory()) {
                resources++;
            }
        }

        boolean pluginYaml = archive.contains("plugin.yml");
        boolean paperPluginYaml = archive.contains("paper-plugin.yml");
        String mainClass = null;
        Optional<JarEntryData> pluginMeta = archive.get("paper-plugin.yml");
        if (pluginMeta.isEmpty()) {
            pluginMeta = archive.get("plugin.yml");
        }
        if (pluginMeta.isPresent()) {
            mainClass = readMainClass(new String(pluginMeta.get().bytes(), StandardCharsets.UTF_8));
        }

        return new ArchiveSummary(archive.size(), classes, resources, javaVersions, pluginYaml, paperPluginYaml, mainClass, SignatureHandler.isSigned(archive));
    }

    static String readMainClass(String yamlText) {
        if (yamlText == null) {
            return null;
        }
        for (String rawLine : yamlText.split("\\R")) {
            String line = rawLine.trim();
            if (line.startsWith("main:")) {
                String value = line.substring("main:".length()).trim();
                if ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'"))) {
                    value = value.substring(1, value.length() - 1);
                }
                return value.isEmpty() ? null : value;
            }
        }
        return null;
    }

    public static String detectPlatform(ArchiveSummary summary) {
        if (summary == null) {
            return "unknown";
        }
        if (summary.paperPluginYaml()) {
            return "paper";
        }
        if (summary.pluginYaml()) {
            return "bukkit";
        }
        return "unknown";
    }
}
