package studio.azstudio.azobfuscator.protection.reference;

import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarEntryData;
import studio.azstudio.azobfuscator.protection.ClassHierarchyResolver;
import studio.azstudio.azobfuscator.protection.HierarchyClassWriter;

import java.util.ArrayList;
import java.util.List;

public final class ReferenceTransformer {

    public static final class Options {
        public final boolean enabled;
        public final boolean indirection;
        public Options(boolean enabled, boolean indirection) {
            this.enabled = enabled;
            this.indirection = indirection;
        }
    }

    private static final String BOOTSTRAP_NAME = "$azs$bs";
    private static final String BOOTSTRAP_DESC = "(Ljava/lang/invoke/MethodHandles$Lookup;Ljava/lang/String;Ljava/lang/invoke/MethodType;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)Ljava/lang/invoke/CallSite;";

    public JarArchive apply(JarArchive archive, Options options) {
        return apply(archive, options, ClassHierarchyResolver.forArchive(archive));
    }

    public JarArchive apply(JarArchive archive, Options options, ClassHierarchyResolver resolver) {
        if (options == null || !options.enabled || !options.indirection) return archive;
        ClassHierarchyResolver hierarchy = resolver == null ? ClassHierarchyResolver.forArchive(archive) : resolver;
        List<JarEntryData> out = new ArrayList<>(archive.entries().size());
        for (JarEntryData entry : archive.entries()) {
            if (!entry.isClassFile()) { out.add(entry); continue; }
            try { out.add(transform(entry, hierarchy)); }
            catch (RuntimeException e) { out.add(entry); }
        }
        return new JarArchive(out);
    }

    private JarEntryData transform(JarEntryData entry, ClassHierarchyResolver resolver) {
        ClassReader reader = new ClassReader(entry.bytes());
        ClassNode node = new ClassNode();
        reader.accept(node, 0);

        boolean changed = false;
        for (MethodNode method : node.methods) {
            if (method.instructions == null) continue;
            if (BOOTSTRAP_NAME.equals(method.name)) continue;
            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; ) {
                AbstractInsnNode next = insn.getNext();
                if (insn instanceof MethodInsnNode mn && mn.getOpcode() == Opcodes.INVOKESTATIC && canHide(node, mn)) {
                    Handle bsm = new Handle(Opcodes.H_INVOKESTATIC, node.name, BOOTSTRAP_NAME, BOOTSTRAP_DESC, false);
                    Object[] bsmArgs = new Object[]{mn.owner, mn.name, mn.desc};
                    InvokeDynamicInsnNode indy = new InvokeDynamicInsnNode("call", mn.desc, bsm, bsmArgs);
                    method.instructions.insertBefore(mn, indy);
                    method.instructions.remove(mn);
                    changed = true;
                }
                insn = next;
            }
        }

        if (!changed) return entry;
        injectBootstrap(node);
        ClassWriter writer = new HierarchyClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS, resolver);
        node.accept(writer);
        return new JarEntryData(entry.name(), writer.toByteArray(), false, entry.time());
    }

    private static boolean canHide(ClassNode node, MethodInsnNode mn) {
        if (!node.name.equals(mn.owner)) return false;
        if (mn.name.startsWith("<")) return false;
        if (mn.name.startsWith("$azs$")) return false;
        // only hide private static methods to avoid access/override surprises
        for (MethodNode m : node.methods) {
            if (m.name.equals(mn.name) && m.desc.equals(mn.desc)) {
                return (m.access & Opcodes.ACC_STATIC) != 0 && (m.access & Opcodes.ACC_PRIVATE) != 0;
            }
        }
        return false;
    }

    private static void injectBootstrap(ClassNode node) {
        for (MethodNode m : node.methods) {
            if (BOOTSTRAP_NAME.equals(m.name) && BOOTSTRAP_DESC.equals(m.desc)) return;
        }
        MethodNode mn = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
                BOOTSTRAP_NAME, BOOTSTRAP_DESC, null, null);
        InsnList il = mn.instructions;
        // MethodType type = MethodType.fromMethodDescriptorString(desc, lookup.lookupClass().getClassLoader())
        il.add(new VarInsnNode(Opcodes.ALOAD, 5));
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/invoke/MethodHandles$Lookup", "lookupClass", "()Ljava/lang/Class;", false));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getClassLoader", "()Ljava/lang/ClassLoader;", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/invoke/MethodType", "fromMethodDescriptorString", "(Ljava/lang/String;Ljava/lang/ClassLoader;)Ljava/lang/invoke/MethodType;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 6));

        // Class owner = Class.forName(owner.replace('/','.'), false, loader)
        il.add(new VarInsnNode(Opcodes.ALOAD, 3));
        il.add(new IntInsnNode(Opcodes.BIPUSH, 47));
        il.add(new IntInsnNode(Opcodes.BIPUSH, 46));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/String", "replace", "(CC)Ljava/lang/String;", false));
        il.add(new InsnNode(Opcodes.ICONST_0));
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/invoke/MethodHandles$Lookup", "lookupClass", "()Ljava/lang/Class;", false));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/Class", "getClassLoader", "()Ljava/lang/ClassLoader;", false));
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/lang/Class", "forName", "(Ljava/lang/String;ZLjava/lang/ClassLoader;)Ljava/lang/Class;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 7));

        // MethodHandle mh = lookup.findStatic(ownerClass, name, type)
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new VarInsnNode(Opcodes.ALOAD, 7));
        il.add(new VarInsnNode(Opcodes.ALOAD, 4));
        il.add(new VarInsnNode(Opcodes.ALOAD, 6));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/invoke/MethodHandles$Lookup", "findStatic", "(Ljava/lang/Class;Ljava/lang/String;Ljava/lang/invoke/MethodType;)Ljava/lang/invoke/MethodHandle;", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, 8));

        il.add(new TypeInsnNode(Opcodes.NEW, "java/lang/invoke/ConstantCallSite"));
        il.add(new InsnNode(Opcodes.DUP));
        il.add(new VarInsnNode(Opcodes.ALOAD, 8));
        il.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/lang/invoke/ConstantCallSite", "<init>", "(Ljava/lang/invoke/MethodHandle;)V", false));
        il.add(new InsnNode(Opcodes.ARETURN));

        mn.maxStack = 5;
        mn.maxLocals = 9;
        node.methods.add(mn);
    }
}
