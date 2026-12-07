package studio.azstudio.azobfuscator.protection.controlflow;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarEntryData;
import studio.azstudio.azobfuscator.protection.ClassHierarchyResolver;
import studio.azstudio.azobfuscator.protection.HierarchyClassWriter;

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
        return apply(archive, options, ClassHierarchyResolver.forArchive(archive));
    }

    public JarArchive apply(JarArchive archive, Options options, ClassHierarchyResolver resolver) {
        if (options == null || !options.enabled) return archive;
        ClassHierarchyResolver hierarchy = resolver == null ? ClassHierarchyResolver.forArchive(archive) : resolver;
        List<JarEntryData> out = new ArrayList<>(archive.entries().size());
        for (JarEntryData entry : archive.entries()) {
            if (!entry.isClassFile()) { out.add(entry); continue; }
            try { out.add(transform(entry, options, hierarchy)); }
            catch (RuntimeException e) { out.add(entry); }
        }
        return new JarArchive(out);
    }

    private JarEntryData transform(JarEntryData entry, Options options, ClassHierarchyResolver resolver) {
        ClassReader reader = new ClassReader(entry.bytes());
        ClassNode node = new ClassNode();
        reader.accept(node, 0);

        boolean changed = false;
        for (MethodNode method : node.methods) {
            if (!eligible(method)) continue;
            changed |= injectOpaqueEntry(method);
            if (!options.light) {
                changed |= injectBogusSwitch(method);
            }
        }

        if (!changed) return entry;
        ClassWriter writer = new HierarchyClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS, resolver);
        node.accept(writer);
        return new JarEntryData(entry.name(), writer.toByteArray(), false, entry.time());
    }

    private static boolean injectOpaqueEntry(MethodNode method) {
        LabelNode cont = new LabelNode();
        InsnList head = new InsnList();
        // if ((System.identityHashCode(Object.class) & 1) == -1) { throw null; }
        head.add(new LdcInsnNode(org.objectweb.asm.Type.getObjectType("java/lang/Object")));
        head.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/System", "identityHashCode", "(Ljava/lang/Object;)I", false));
        head.add(new InsnNode(Opcodes.ICONST_1));
        head.add(new InsnNode(Opcodes.IAND));
        head.add(new InsnNode(Opcodes.ICONST_M1));
        head.add(new JumpInsnNode(Opcodes.IF_ICMPNE, cont));
        head.add(new InsnNode(Opcodes.ACONST_NULL));
        head.add(new InsnNode(Opcodes.ATHROW));
        head.add(cont);

        AbstractInsnNode insertBefore = method.instructions.getFirst();
        while (insertBefore != null && (insertBefore instanceof LabelNode || insertBefore instanceof LineNumberNode || insertBefore instanceof FrameNode)) {
            insertBefore = insertBefore.getNext();
        }
        if (insertBefore == null) return false;
        method.instructions.insertBefore(insertBefore, head);
        return true;
    }

    private static boolean injectBogusSwitch(MethodNode method) {
        // Insert opaque branch before first return: if (opaqueTrue) goto real; else dead block.
        AbstractInsnNode ret = null;
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            int op = insn.getOpcode();
            if (op >= Opcodes.IRETURN && op <= Opcodes.RETURN) { ret = insn; break; }
        }
        if (ret == null) return false;
        LabelNode real = new LabelNode();
        LabelNode dead = new LabelNode();
        LabelNode dead2 = new LabelNode();
        InsnList block = new InsnList();
        block.add(new LdcInsnNode(org.objectweb.asm.Type.getObjectType("java/lang/String")));
        block.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/System", "identityHashCode", "(Ljava/lang/Object;)I", false));
        block.add(new InsnNode(Opcodes.DUP));
        block.add(new InsnNode(Opcodes.ICONST_1));
        block.add(new InsnNode(Opcodes.IADD));
        block.add(new InsnNode(Opcodes.IMUL));
        block.add(new InsnNode(Opcodes.ICONST_1));
        block.add(new InsnNode(Opcodes.IAND));
        block.add(new JumpInsnNode(Opcodes.IFEQ, real));
        // dead path
        block.add(dead);
        block.add(new InsnNode(Opcodes.ICONST_0));
        block.add(new JumpInsnNode(Opcodes.IFEQ, dead2));
        block.add(new InsnNode(Opcodes.ACONST_NULL));
        block.add(new InsnNode(Opcodes.ATHROW));
        block.add(dead2);
        block.add(new TypeInsnNode(Opcodes.NEW, "java/lang/RuntimeException"));
        block.add(new InsnNode(Opcodes.DUP));
        block.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/lang/RuntimeException", "<init>", "()V", false));
        block.add(new InsnNode(Opcodes.ATHROW));
        block.add(real);
        method.instructions.insertBefore(ret, block);
        return true;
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
}
