package studio.azstudio.azobfuscator.analysis;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.FieldInsnNode;

import java.util.Locale;

public final class MethodScanner {
    private MethodScanner() {}

    public static void scan(ClassAnalysis analysis, MethodNode method) {
        boolean hasDynamicStringConcat = false;
        for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
            if (insn instanceof MethodInsnNode m) {
                analysis.addReferencedClass(m.owner);
                AsmUtils.referencedInternalNames(m.desc).forEach(analysis::addReferencedClass);
                detectReflectionCall(analysis, m);
            } else if (insn instanceof FieldInsnNode f) {
                analysis.addReferencedClass(f.owner);
                AsmUtils.referencedInternalNames(f.desc).forEach(analysis::addReferencedClass);
            } else if (insn instanceof TypeInsnNode t) {
                analysis.addReferencedClass(t.desc);
            } else if (insn instanceof LdcInsnNode ldc) {
                Object cst = ldc.cst;
                if (cst instanceof Type type) {
                    if (type.getSort() == Type.OBJECT || type.getSort() == Type.ARRAY) {
                        AsmUtils.referencedInternalNames(type.getDescriptor()).forEach(analysis::addReferencedClass);
                        if (type.getSort() == Type.OBJECT) {
                            analysis.addReflectionPattern("Class constant/reference: " + type.getInternalName());
                        }
                    }
                } else if (cst instanceof String s) {
                    detectReflectionString(analysis, s);
                } else if (cst instanceof Handle handle) {
                    analysis.addReferencedClass(handle.getOwner());
                    analysis.addReflectionPattern("Method handle constant: " + handle.getOwner() + "." + handle.getName());
                }
            } else if (insn instanceof InvokeDynamicInsnNode indy) {
                detectInvokeDynamic(analysis, indy);
                for (Object bsmArg : indy.bsmArgs) {
                    if (bsmArg instanceof Handle handle) {
                        analysis.addReferencedClass(handle.getOwner());
                        AsmUtils.referencedInternalNames(handle.getDesc()).forEach(analysis::addReferencedClass);
                    } else if (bsmArg instanceof Type type) {
                        AsmUtils.referencedInternalNames(type.getDescriptor()).forEach(analysis::addReferencedClass);
                    }
                }
            }
        }
    }

    private static void detectReflectionCall(ClassAnalysis analysis, MethodInsnNode m) {
        String owner = m.owner;
        String name = m.name;
        if ("java/lang/Class".equals(owner)) {
            if ("forName".equals(name) || "getDeclaredMethod".equals(name) || "getDeclaredField".equals(name)
                    || "getMethod".equals(name) || "getField".equals(name) || "getDeclaredConstructor".equals(name)
                    || "getConstructor".equals(name) || "getDeclaredMethods".equals(name) || "getDeclaredFields".equals(name)) {
                analysis.addReflectionPattern("Class." + name);
            }
        }
        if ("java/lang/reflect/Method".equals(owner) && "invoke".equals(name)) {
            analysis.addReflectionPattern("Method.invoke");
        }
        if ("java/lang/reflect/Field".equals(owner) && ("get".equals(name) || "set".equals(name) || name.startsWith("get") || name.startsWith("set"))) {
            analysis.addReflectionPattern("Field." + name);
        }
        if ("java/lang/reflect/Constructor".equals(owner) && "newInstance".equals(name)) {
            analysis.addReflectionPattern("Constructor.newInstance");
        }
        if ("java/lang/invoke/MethodHandles$Lookup".equals(owner)) {
            analysis.addReflectionPattern("MethodHandles.Lookup." + name);
        }
        if ("java/lang/ClassLoader".equals(owner) && "loadClass".equals(name)) {
            analysis.addReflectionPattern("ClassLoader.loadClass");
        }
        if (name.toLowerCase(Locale.ROOT).contains("defineclass")) {
            analysis.addReflectionPattern(owner + "." + name);
        }
    }

    private static void detectInvokeDynamic(ClassAnalysis analysis, InvokeDynamicInsnNode indy) {
        String bsmOwner = indy.bsm == null ? "" : indy.bsm.getOwner();
        if ("java/lang/invoke/StringConcatFactory".equals(bsmOwner)) return;
        if ("java/lang/invoke/LambdaMetafactory".equals(bsmOwner)) return;
        if ("java/lang/runtime/ObjectMethods".equals(bsmOwner)) return;
        if ("java/lang/runtime/SwitchBootstraps".equals(bsmOwner)) return;
        if ("java/lang/runtime/ConstantBootstraps".equals(bsmOwner)) return;
        analysis.addReflectionPattern("invokedynamic: " + indy.name + indy.desc + " (bsm=" + bsmOwner + ")");
    }

    private static void detectReflectionString(ClassAnalysis analysis, String value) {
        // Heuristic only: string literals that look like class names may be reflection targets.
        if (value == null || !value.contains(".")) return;
        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".yml") || lower.endsWith(".yaml") || lower.endsWith(".json") || lower.endsWith(".properties")
                || lower.endsWith(".txt") || lower.endsWith(".xml") || lower.endsWith(".png") || lower.endsWith(".html")) {
            return;
        }
        if (!value.matches("[a-zA-Z_$][a-zA-Z0-9_$.]+(\\.[a-zA-Z_$][a-zA-Z0-9_$]*)+")) return;
        String[] parts = value.split("\\.");
        String last = parts[parts.length - 1];
        boolean knownPrefix = value.startsWith("java.") || value.startsWith("javax.") || value.startsWith("org.bukkit.")
                || value.startsWith("io.papermc.") || value.startsWith("net.minecraft.") || value.startsWith("com.mojang.")
                || value.startsWith("net.md_5.");
        boolean classLike = parts.length >= 3 && !last.isEmpty() && Character.isUpperCase(last.charAt(0));
        if (knownPrefix || classLike) {
            analysis.addReflectionPattern("String class literal: " + value);
        }
    }
}
