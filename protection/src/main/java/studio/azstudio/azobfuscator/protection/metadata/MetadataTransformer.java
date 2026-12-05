package studio.azstudio.azobfuscator.protection.metadata;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LineNumberNode;
import org.objectweb.asm.tree.MethodNode;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarEntryData;

import java.util.ArrayList;
import java.util.List;

public final class MetadataTransformer {

    public static final class Options {
        public final boolean enabled;
        public final boolean removeSourceFile;
        public final boolean removeLocalVariables;
        public final boolean removeLineNumbers;
        public final boolean preserveAnnotations;
        public final boolean preserveSignatures;

        public Options(boolean enabled, boolean removeSourceFile, boolean removeLocalVariables,
                       boolean removeLineNumbers, boolean preserveAnnotations, boolean preserveSignatures) {
            this.enabled = enabled;
            this.removeSourceFile = removeSourceFile;
            this.removeLocalVariables = removeLocalVariables;
            this.removeLineNumbers = removeLineNumbers;
            this.preserveAnnotations = preserveAnnotations;
            this.preserveSignatures = preserveSignatures;
        }
    }

    public JarArchive apply(JarArchive archive, Options options) {
        if (options == null || !options.enabled) return archive;
        List<JarEntryData> out = new ArrayList<>(archive.entries().size());
        for (JarEntryData entry : archive.entries()) {
            if (!entry.isClassFile()) {
                out.add(entry);
                continue;
            }
            try { out.add(transform(entry, options)); }
            catch (RuntimeException e) { out.add(entry); }
        }
        return new JarArchive(out);
    }

    private JarEntryData transform(JarEntryData entry, Options options) {
        ClassReader reader = new ClassReader(entry.bytes());
        ClassNode node = new ClassNode();
        reader.accept(node, 0);

        boolean changed = false;
        if (options.removeSourceFile && (node.sourceFile != null || node.sourceDebug != null)) {
            node.sourceFile = null;
            node.sourceDebug = null;
            changed = true;
        }
        if (!options.preserveSignatures && node.signature != null) {
            // only when explicitly not preserved; default is preserve
            node.signature = null;
            changed = true;
        }

        for (MethodNode method : node.methods) {
            if (options.removeLocalVariables && method.localVariables != null && !method.localVariables.isEmpty()) {
                method.localVariables.clear();
                changed = true;
            }
            if (method.parameters != null && options.removeLocalVariables) {
                // parameter names are debug-ish; keep parameter metadata structure by clearing names only when present
                // but preserve annotations/flags - leave as-is to avoid behavioral changes.
            }
            if (options.removeLineNumbers && method.instructions != null) {
                AbstractInsnNode insn = method.instructions.getFirst();
                while (insn != null) {
                    AbstractInsnNode next = insn.getNext();
                    if (insn instanceof LineNumberNode) {
                        method.instructions.remove(insn);
                        changed = true;
                    }
                    insn = next;
                }
            }
            if (!options.preserveAnnotations) {
                // only if explicitly disabled
                if (method.visibleAnnotations != null) { method.visibleAnnotations = null; changed = true; }
                if (method.invisibleAnnotations != null) { method.invisibleAnnotations = null; changed = true; }
                if (method.visibleParameterAnnotations != null) { method.visibleParameterAnnotations = null; changed = true; }
                if (method.invisibleParameterAnnotations != null) { method.invisibleParameterAnnotations = null; changed = true; }
            }
        }

        if (!options.preserveAnnotations) {
            if (node.visibleAnnotations != null) { node.visibleAnnotations = null; changed = true; }
            if (node.invisibleAnnotations != null) { node.invisibleAnnotations = null; changed = true; }
            if (node.visibleTypeAnnotations != null) { node.visibleTypeAnnotations = null; changed = true; }
            if (node.invisibleTypeAnnotations != null) { node.invisibleTypeAnnotations = null; changed = true; }
            for (var f : node.fields) {
                if (f.visibleAnnotations != null) { f.visibleAnnotations = null; changed = true; }
                if (f.invisibleAnnotations != null) { f.invisibleAnnotations = null; changed = true; }
            }
        }

        if (!changed) return entry;
        ClassWriter writer = new ClassWriter(0);
        node.accept(writer);
        return new JarEntryData(entry.name(), writer.toByteArray(), false, entry.time());
    }
}
