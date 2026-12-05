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
        try (java.io.BufferedWriter w = Files.newBufferedWriter(outputPath, StandardCharsets.UTF_8)) {
            w.write("# AzObfuscator mappings\n");
            appendSection(w, "CLASS", registry.classes());
            appendSection(w, "METHOD", registry.methods());
            appendSection(w, "FIELD", registry.fields());
            appendSection(w, "PACKAGE", registry.packages());
        }
    }

    private static void appendSection(java.io.BufferedWriter w, String type, Map<String, String> map) throws IOException {
        for (Map.Entry<String, String> e : map.entrySet()) {
            w.write(type);
            w.write('\t');
            w.write(e.getKey());
            w.write('\t');
            w.write(e.getValue());
            w.write('\n');
        }
    }
}
