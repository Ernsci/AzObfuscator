package studio.azstudio.azobfuscator.mapping;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class MappingValidator {
    private MappingValidator() {}

    public static List<String> validate(MappingRegistry registry) {
        List<String> errors = new ArrayList<>();
        if (registry == null) {
            errors.add("Mapping registry is null");
            return errors;
        }

        // class collisions
        Set<String> seenClassTargets = new HashSet<>();
        for (Map.Entry<String, String> e : registry.classes().entrySet()) {
            if (e.getKey() == null || e.getKey().isBlank()) errors.add("Empty class mapping key");
            if (e.getValue() == null || e.getValue().isBlank()) errors.add("Empty class mapping value for " + e.getKey());
            if (e.getValue() != null && !isValidInternalName(e.getValue())) errors.add("Invalid class mapping target: " + e.getValue());
            if (!seenClassTargets.add(e.getValue())) errors.add("Duplicate class mapping target: " + e.getValue());
        }

        // method collisions (owner + newName + desc)
        Map<String, String> methodTargets = new HashMap<>();
        for (Map.Entry<String, String> e : registry.methods().entrySet()) {
            String key = e.getKey();
            String newName = e.getValue();
            String[] parts = splitMethodKey(key);
            if (parts == null) { errors.add("Invalid method mapping key: " + key); continue; }
            if (!isValidIdentifier(newName)) errors.add("Invalid method mapping name: " + newName + " for " + key);
            String target = parts[0] + "." + newName + parts[2];
            String existing = methodTargets.put(target, key);
            if (existing != null && !existing.equals(key)) {
                errors.add("Method mapping collision: " + existing + " and " + key + " both map to " + target);
            }
        }

        // field collisions
        Map<String, String> fieldTargets = new HashMap<>();
        for (Map.Entry<String, String> e : registry.fields().entrySet()) {
            String key = e.getKey();
            String newName = e.getValue();
            String[] parts = splitFieldKey(key);
            if (parts == null) { errors.add("Invalid field mapping key: " + key); continue; }
            if (!isValidIdentifier(newName)) errors.add("Invalid field mapping name: " + newName + " for " + key);
            String target = parts[0] + "." + newName + ":" + parts[2];
            String existing = fieldTargets.put(target, key);
            if (existing != null && !existing.equals(key)) {
                errors.add("Field mapping collision: " + existing + " and " + key + " both map to " + target);
            }
        }

        return errors;
    }

    private static String[] splitMethodKey(String key) {
        int dot = key.indexOf('.');
        int paren = key.indexOf('(');
        if (dot < 0 || paren < 0 || paren <= dot + 1) return null;
        return new String[]{key.substring(0, dot), key.substring(dot + 1, paren), key.substring(paren)};
    }

    private static boolean isValidInternalName(String name) {
        if (name == null || name.isBlank()) return false;
        for (String part : name.split("/")) {
            if (!isValidIdentifier(part)) return false;
        }
        return true;
    }

    private static boolean isValidIdentifier(String name) {
        if (name == null || name.isEmpty()) return false;
        if (!Character.isJavaIdentifierStart(name.charAt(0))) return false;
        for (int i = 1; i < name.length(); i++) {
            if (!Character.isJavaIdentifierPart(name.charAt(i))) return false;
        }
        return true;
    }

    private static String[] splitFieldKey(String key) {
        int dot = key.indexOf('.');
        int colon = key.lastIndexOf(':');
        if (dot < 0 || colon < 0 || colon <= dot + 1) return null;
        return new String[]{key.substring(0, dot), key.substring(dot + 1, colon), key.substring(colon + 1)};
    }
}
