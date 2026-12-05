package studio.azstudio.azobfuscator.mapping;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

public final class MappingExporter {
    private MappingExporter() {}

    public static void export(MappingRegistry registry, Path outputPath) throws IOException {
        if (outputPath == null) return;
        Path parent = outputPath.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        StringBuilder sb = new StringBuilder();
        sb.append("# AzObfuscator mappings\n");
        appendSection(sb, "CLASS", registry.classes());
        appendSection(sb, "METHOD", registry.methods());
        appendSection(sb, "FIELD", registry.fields());
        appendSection(sb, "PACKAGE", registry.packages());
        Files.writeString(outputPath, sb.toString(), StandardCharsets.UTF_8);
    }

    private static void appendSection(StringBuilder sb, String type, Map<String, String> map) {
        for (Map.Entry<String, String> e : map.entrySet()) {
            sb.append(type).append('\t').append(e.getKey()).append('\t').append(e.getValue()).append('\n');
        }
    }
}
