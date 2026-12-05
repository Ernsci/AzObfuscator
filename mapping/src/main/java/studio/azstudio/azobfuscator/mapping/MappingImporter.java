package studio.azstudio.azobfuscator.mapping;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class MappingImporter {
    private MappingImporter() {}

    public static MappingRegistry load(Path path) throws IOException {
        MappingRegistry registry = new MappingRegistry();
        if (path == null || !Files.exists(path)) return registry;
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        for (String line : lines) {
            if (line == null) continue;
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) continue;
            String[] parts = t.split("\t");
            if (parts.length != 3) continue;
            String type = parts[0].trim();
            String from = parts[1].trim();
            String to = parts[2].trim();
            switch (type) {
                case "CLASS" -> registry.mapClass(from, to);
                case "METHOD" -> registry.mapMethod(from, to);
                case "FIELD" -> registry.mapField(from, to);
                case "PACKAGE" -> registry.mapPackage(from, to);
                default -> { }
            }
        }
        return registry;
    }
}
