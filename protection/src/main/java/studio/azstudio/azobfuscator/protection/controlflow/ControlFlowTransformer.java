package studio.azstudio.azobfuscator.protection.controlflow;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarEntryData;

import java.util.ArrayList;
import java.util.List;

public final class ControlFlowTransformer {

    public static final class Options {
        public final boolean enabled;
        public final boolean light;
        public Options(boolean enabled, boolean light) {
            this.enabled = enabled;
            this.light = light;
        }
    }

    public JarArchive apply(JarArchive archive, Options options) {
        if (options == null || !options.enabled) return archive;
        List<JarEntryData> out = new ArrayList<>(archive.entries().size());
        for (JarEntryData entry : archive.entries()) {
            if (!entry.isClassFile()) { out.add(entry); continue; }
            out.add(transform(entry, options));
        }
        return new JarArchive(out);
    }

    private JarEntryData transform(JarEntryData entry, Options options) {
        ClassReader reader = new ClassReader(entry.bytes());
        ClassNode node = new ClassNode();
        reader.accept(node, 0);

        boolean changed = false;
        for (MethodNode method : node.methods) {
            if (!eligible(method)) continue;
            // Light, verifiable transform: insert opaque predicate dead branch at method start.
            // if ((System.identityHashCode(Object.class) & 1) == -1) { throw null; }
            LabelNode dead = new LabelNode();
            LabelNode cont = new LabelNode();
            InsnList head = new InsnList();
            head.add(new LdcInsnNode(org.objectweb.asm.Type.getObjectType("java/lang/Object")));
            head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/System", "identityHashCode", "(Ljava/lang/Object;)I", false));
            head.add(new InsnNode(Opcodes.ICONST_1));
            head.add(new InsnNode(Opcodes.IAND));
            head.add(new InsnNode(Opcodes.ICONST_M1));
            head.add(new JumpInsnNode(Opcodes.IF_ICMPNE, cont));
            head.add(dead);
            head.add(new InsnNode(Opcodes.ACONST_NULL));
            head.add(new InsnNode(Opcodes.ATHROW));
            head.add(cont);

            AbstractInsnNode insertBefore = method.instructions.getFirst();
            while (insertBefore != null && (insertBefore instanceof LabelNode || insertBefore instanceof LineNumberNode || insertBefore instanceof FrameNode)) {
                insertBefore = insertBefore.getNext();
            }
            if (insertBefore == null) continue;
            method.instructions.insertBefore(insertBefore, head);
            changed = true;
            if (options.light) {
                // one pass only for light mode
            }
        }

        if (!changed) return entry;
        ClassWriter writer = new SafeClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        node.accept(writer);
        return new JarEntryData(entry.name(), writer.toByteArray(), false, entry.time());
    }

    private static boolean eligible(MethodNode method) {
        if (method.instructions == null || method.instructions.size() == 0) return false;
        if ((method.access & Opcodes.ACC_ABSTRACT) != 0) return false;
        if ((method.access & Opcodes.ACC_NATIVE) != 0) return false;
        if ((method.access & Opcodes.ACC_SYNCHRONIZED) != 0) return false;
        if ((method.access & Opcodes.ACC_BRIDGE) != 0) return false;
        // Preserve constructors/static initializers and exception handlers as spec requires
        if ("<init>".equals(method.name) || "<clinit>".equals(method.name)) return false;
        if (method.tryCatchBlocks != null && !method.tryCatchBlocks.isEmpty()) return false;
        return true;
    }

    private static final class SafeClassWriter extends ClassWriter {
        SafeClassWriter(int flags) { super(flags); }
        @Override
        protected String getCommonSuperClass(String type1, String type2) {
            try { return super.getCommonSuperClass(type1, type2); }
            catch (Throwable ignored) { return "java/lang/Object"; }
        }
    }
}
