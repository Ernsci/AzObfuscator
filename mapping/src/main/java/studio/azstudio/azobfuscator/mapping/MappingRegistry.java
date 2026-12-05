package studio.azstudio.azobfuscator.mapping;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public final class MappingRegistry {
    private final Map<String, String> classMappings = new LinkedHashMap<>();
    private final Map<String, String> methodMappings = new LinkedHashMap<>();
    private final Map<String, String> fieldMappings = new LinkedHashMap<>();
    private final Map<String, String> packageMappings = new LinkedHashMap<>();

    public void mapClass(String originalInternalName, String renamedInternalName) {
        put(classMappings, originalInternalName, renamedInternalName);
    }

    public void mapMethod(String key, String renamedName) {
        put(methodMappings, key, renamedName);
    }

    public void mapField(String key, String renamedName) {
        put(fieldMappings, key, renamedName);
    }

    public void mapPackage(String originalPackage, String renamedPackage) {
        put(packageMappings, originalPackage, renamedPackage);
    }

    public Map<String, String> classes() { return Collections.unmodifiableMap(classMappings); }
    public Map<String, String> methods() { return Collections.unmodifiableMap(methodMappings); }
    public Map<String, String> fields() { return Collections.unmodifiableMap(fieldMappings); }
    public Map<String, String> packages() { return Collections.unmodifiableMap(packageMappings); }

    public String mapClassName(String internalName) {
        return classMappings.getOrDefault(internalName, internalName);
    }

    public String mapMethodName(String key, String originalName) {
        return methodMappings.getOrDefault(key, originalName);
    }

    public String mapFieldName(String key, String originalName) {
        return fieldMappings.getOrDefault(key, originalName);
    }

    public static String methodKey(String owner, String name, String desc) {
        return owner + "." + name + desc;
    }

    public static String fieldKey(String owner, String name, String desc) {
        return owner + "." + name + ":" + desc;
    }

    public boolean isEmpty() {
        return classMappings.isEmpty() && methodMappings.isEmpty() && fieldMappings.isEmpty() && packageMappings.isEmpty();
    }

    public int size() {
        return classMappings.size() + methodMappings.size() + fieldMappings.size() + packageMappings.size();
    }

    private static void put(Map<String, String> map, String key, String value) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");
        String existing = map.putIfAbsent(key, value);
        if (existing != null && !existing.equals(value)) {
            throw new IllegalArgumentException("Mapping conflict for " + key + ": " + existing + " vs " + value);
        }
    }
}
