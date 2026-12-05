package studio.azstudio.azobfuscator.analysis;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodNode;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarEntryData;

import java.util.List;

public final class ClassAnalyzer {
    private ClassAnalyzer() {}

    public static AnalysisResult analyze(JarArchive archive) {
        AnalysisResult result = new AnalysisResult();
        java.util.Set<String> versionedInternals = new java.util.HashSet<>();
        for (JarEntryData entry : archive.entries()) {
            if (entry.isVersionedClassFile()) {
                try {
                    ClassReader reader = new ClassReader(entry.bytes());
                    versionedInternals.add(reader.getClassName());
                } catch (Exception ignored) {
                    // ignore
                }
            }
        }
        for (JarEntryData entry : archive.entries()) {
            if (!entry.isClassFile() || entry.isVersionedClassFile()) continue;
            try {
                ClassReader reader = new ClassReader(entry.bytes());
                ClassNode node = new ClassNode();
                reader.accept(node, ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
                ClassAnalysis analysis = analyzeClass(node);
                result.classes().put(node.name, analysis);
            } catch (Exception e) {
                result.addWarning("Failed to analyze class " + entry.name() + ": " + e.getMessage());
            }
        }
        for (String internal : versionedInternals) {
            ClassAnalysis ca = result.getClass(internal);
            if (ca != null) {
                ca.classSymbol().mark(SafetyClassification.PRESERVE, "Multi-release versioned class");
                ca.methods().values().forEach(r -> r.mark(SafetyClassification.PRESERVE, "Multi-release versioned class"));
                ca.fields().values().forEach(r -> r.mark(SafetyClassification.PRESERVE, "Multi-release versioned class"));
            }
        }
        return result;
    }

    static ClassAnalysis analyzeClass(ClassNode node) {
        SymbolRecord classSymbol = new SymbolRecord(SymbolKind.CLASS, node.name, node.name, "L" + node.name + ";", node.access, SafetyClassification.SAFE);
        ClassAnalysis analysis = new ClassAnalysis(node, classSymbol);

        collectAnnotations(analysis, node.visibleAnnotations);
        collectAnnotations(analysis, node.invisibleAnnotations);

        if (node.superName != null) analysis.addReferencedClass(node.superName);
        if (node.interfaces != null) node.interfaces.forEach(analysis::addReferencedClass);
        if (node.outerClass != null) analysis.addReferencedClass(node.outerClass);
        if (node.nestHostClass != null) analysis.addReferencedClass(node.nestHostClass);
        if (node.nestMembers != null) node.nestMembers.forEach(analysis::addReferencedClass);

        for (FieldNode field : node.fields) {
            SymbolRecord record = new SymbolRecord(SymbolKind.FIELD, node.name, field.name, field.desc, field.access, SafetyClassification.SAFE);
            analysis.fields().put(field.name + field.desc, record);
            collectAnnotations(analysis, field.visibleAnnotations);
            collectAnnotations(analysis, field.invisibleAnnotations);
            analysis.addReferencedClass(nullSafeTypeOwner(field.desc));
            AsmUtils.referencedInternalNames(field.desc).forEach(analysis::addReferencedClass);
        }

        for (MethodNode method : node.methods) {
            SymbolRecord record = new SymbolRecord(SymbolKind.METHOD, node.name, method.name, method.desc, method.access, SafetyClassification.SAFE);
            analysis.methods().put(method.name + method.desc, record);
            collectAnnotations(analysis, method.visibleAnnotations);
            collectAnnotations(analysis, method.invisibleAnnotations);
            AsmUtils.referencedInternalNames(method.desc).forEach(analysis::addReferencedClass);
            if (method.exceptions != null) method.exceptions.forEach(analysis::addReferencedClass);
        }

        return analysis;
    }

    private static void collectAnnotations(ClassAnalysis analysis, List<AnnotationNode> annotations) {
        if (annotations == null) return;
        for (AnnotationNode ann : annotations) {
            String desc = ann.desc;
            SetFromDesc(analysis, desc);
        }
    }

    private static void SetFromDesc(ClassAnalysis analysis, String desc) {
        for (String ref : AsmUtils.referencedInternalNames(desc)) {
            analysis.addReferencedClass(ref);
            analysis.addAnnotation(ref);
        }
    }

    private static String nullSafeTypeOwner(String desc) {
        // handled by AsmUtils; keep method for clarity
        return null;
    }
}
