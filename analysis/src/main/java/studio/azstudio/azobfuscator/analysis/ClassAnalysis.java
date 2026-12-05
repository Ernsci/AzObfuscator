package studio.azstudio.azobfuscator.analysis;

import org.objectweb.asm.tree.ClassNode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ClassAnalysis {
    private final ClassNode classNode;
    private final SymbolRecord classSymbol;
    private final Map<String, SymbolRecord> methods = new LinkedHashMap<>();
    private final Map<String, SymbolRecord> fields = new LinkedHashMap<>();
    private final Set<String> referencedClasses = new LinkedHashSet<>();
    private final Set<String> reflectionPatterns = new LinkedHashSet<>();
    private final Set<String> annotations = new LinkedHashSet<>();
    private final List<String> warnings = new ArrayList<>();

    public ClassAnalysis(ClassNode classNode, SymbolRecord classSymbol) {
        this.classNode = classNode;
        this.classSymbol = classSymbol;
    }

    public ClassNode classNode() { return classNode; }
    public SymbolRecord classSymbol() { return classSymbol; }
    public Map<String, SymbolRecord> methods() { return methods; }
    public Map<String, SymbolRecord> fields() { return fields; }
    public Set<String> referencedClasses() { return Collections.unmodifiableSet(referencedClasses); }
    public Set<String> reflectionPatterns() { return Collections.unmodifiableSet(reflectionPatterns); }
    public Set<String> annotations() { return Collections.unmodifiableSet(annotations); }
    public List<String> warnings() { return Collections.unmodifiableList(warnings); }

    public void addReferencedClass(String internalName) {
        if (internalName != null && !internalName.isBlank()) {
            referencedClasses.add(internalName);
        }
    }

    public void addReflectionPattern(String pattern) {
        if (pattern != null && !pattern.isBlank()) {
            reflectionPatterns.add(pattern);
        }
    }

    public void addAnnotation(String annotation) {
        if (annotation != null && !annotation.isBlank()) {
            annotations.add(annotation);
        }
    }

    public void addWarning(String warning) {
        if (warning != null && !warning.isBlank()) {
            warnings.add(warning);
        }
    }

    public String internalName() {
        return classNode.name;
    }
}
