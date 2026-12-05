package studio.azstudio.azobfuscator.archive;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class JarArchive {

    private final List<JarEntryData> entries;
    private final Map<String, JarEntryData> entriesByName;

    public JarArchive(List<JarEntryData> entries) {
        List<JarEntryData> copy = new ArrayList<>(entries);
        Map<String, JarEntryData> byName = new LinkedHashMap<>();
        for (JarEntryData entry : copy) {
            if (byName.putIfAbsent(entry.name(), entry) != null) {
                throw new IllegalArgumentException("Duplicate JAR entry: " + entry.name());
            }
        }
        this.entries = Collections.unmodifiableList(copy);
        this.entriesByName = Collections.unmodifiableMap(byName);
    }

    public List<JarEntryData> entries() {
        return entries;
    }

    public Optional<JarEntryData> get(String name) {
        return Optional.ofNullable(entriesByName.get(name));
    }

    public boolean contains(String name) {
        return entriesByName.containsKey(name);
    }

    public int size() {
        return entries.size();
    }

    public long classCount() {
        return entries.stream().filter(JarEntryData::isClassFile).count();
    }

    public long resourceCount() {
        return entries.stream().filter(e -> !e.directory() && !e.isClassFile()).count();
    }
}
