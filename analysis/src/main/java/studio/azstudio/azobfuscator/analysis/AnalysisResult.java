package studio.azstudio.azobfuscator.analysis;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class AnalysisResult {
    private final Map<String, ClassAnalysis> classes = new LinkedHashMap<>();
    private final Map<String, Set<String>> classToChildren = new LinkedHashMap<>();
    private final Set<String> externalReferencedClasses = new LinkedHashSet<>();
    private final List<String> warnings = new ArrayList<>();
    private String detectedPlatform = "unknown";
    private String pluginMainClass;

    public Map<String, ClassAnalysis> classes() { return classes; }
    public Map<String, Set<String>> classToChildren() { return classToChildren; }
    public Set<String> externalReferencedClasses() { return externalReferencedClasses; }
    public List<String> warnings() { return Collections.unmodifiableList(warnings); }
    public String detectedPlatform() { return detectedPlatform; }
    public String pluginMainClass() { return pluginMainClass; }

    public void setDetectedPlatform(String detectedPlatform) { this.detectedPlatform = detectedPlatform; }
    public void setPluginMainClass(String pluginMainClass) { this.pluginMainClass = pluginMainClass; }

    public void addWarning(String warning) {
        if (warning != null && !warning.isBlank()) warnings.add(warning);
    }

    public ClassAnalysis getClass(String internalName) {
        return classes.get(internalName);
    }

    public boolean isPluginClass(String internalName) {
        return classes.containsKey(internalName);
    }
}
