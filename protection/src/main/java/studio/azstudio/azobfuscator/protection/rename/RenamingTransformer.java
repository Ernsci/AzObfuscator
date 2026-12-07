package studio.azstudio.azobfuscator.protection.rename;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.tree.ClassNode;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarEntryData;
import studio.azstudio.azobfuscator.mapping.MappingRegistry;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class RenamingTransformer {

    public JarArchive apply(JarArchive archive, MappingRegistry registry) {
        List<JarEntryData> out = new ArrayList<>();
        for (JarEntryData entry : archive.entries()) {
            try {
                if (entry.isClassFile()) {
                    out.add(remapClassEntry(entry, registry));
                } else if (!entry.directory() && entry.name().startsWith("META-INF/services/")) {
                    out.add(remapServiceLoader(entry, registry));
                } else if (!entry.directory() && isPluginMetadata(entry.name())) {
                    out.add(remapPluginMetadata(entry, registry));
                } else {
                    out.add(entry);
                }
            } catch (RuntimeException e) {
                out.add(entry);
            }
        }
        return new JarArchive(out);
    }

    private JarEntryData remapClassEntry(JarEntryData entry, MappingRegistry registry) {
        ClassReader reader = new ClassReader(entry.bytes());
        ClassNode node = new ClassNode();
        ClassRemapper remapper = new ClassRemapper(node, new RegistryRemapper(registry));
        reader.accept(remapper, 0);
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        String oldName = reader.getClassName();
        String newName = registry.mapClassName(oldName);
        // Preserve multi-release versioned entry paths to avoid collisions and keep MRJ structure.
        String newEntryName = entry.isVersionedClassFile() ? entry.name() : (newName + ".class");
        return new JarEntryData(newEntryName, writer.toByteArray(), false, entry.time());
    }

    private JarEntryData remapServiceLoader(JarEntryData entry, MappingRegistry registry) {
        String text = new String(entry.bytes(), StandardCharsets.UTF_8);
        String result = rebuildLines(text, registry);
        return new JarEntryData(entry.name(), result.getBytes(StandardCharsets.UTF_8), false, entry.time());
    }

    private String rebuildLines(String text, MappingRegistry registry) {
        String[] lines = text.split("\\R", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                String internal = trimmed.replace('.', '/');
                String mapped = registry.mapClassName(internal).replace('/', '.');
                // preserve indentation
                int indent = 0;
                while (indent < line.length() && Character.isWhitespace(line.charAt(indent))) indent++;
                sb.append(line, 0, indent).append(mapped);
            } else {
                sb.append(line);
            }
            if (i < lines.length - 1) sb.append('\n');
        }
        return sb.toString();
    }

    private JarEntryData remapPluginMetadata(JarEntryData entry, MappingRegistry registry) {
        String text = new String(entry.bytes(), StandardCharsets.UTF_8);
        String[] lines = text.split("\\R", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String trimmed = line.trim();
            String matchedKey = null;
            if (trimmed.startsWith("main:")) matchedKey = "main:";
            else if (trimmed.startsWith("loader:")) matchedKey = "loader:";
            else if (trimmed.startsWith("bootstrapper:")) matchedKey = "bootstrapper:";
            if (matchedKey != null) {
                String prefix = line.substring(0, line.indexOf(matchedKey) + matchedKey.length());
                String value = trimmed.substring(matchedKey.length()).trim();
                String quote = "";
                if ((value.startsWith("\"") && value.endsWith("\"")) || (value.startsWith("'") && value.endsWith("'"))) {
                    quote = value.substring(0, 1);
                    value = value.substring(1, value.length() - 1);
                }
                String internal = value.replace('.', '/');
                String mapped = registry.mapClassName(internal).replace('/', '.');
                sb.append(prefix).append(' ').append(quote).append(mapped).append(quote);
            } else {
                sb.append(line);
            }
            if (i < lines.length - 1) sb.append('\n');
        }
        return new JarEntryData(entry.name(), sb.toString().getBytes(StandardCharsets.UTF_8), false, entry.time());
    }

    private boolean isPluginMetadata(String name) {
        return "plugin.yml".equals(name) || "paper-plugin.yml".equals(name);
    }
}
