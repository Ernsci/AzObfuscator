package studio.azstudio.azobfuscator.protection.strings;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import studio.azstudio.azobfuscator.archive.JarArchive;
import studio.azstudio.azobfuscator.archive.JarEntryData;
import studio.azstudio.azobfuscator.protection.ClassHierarchyResolver;
import studio.azstudio.azobfuscator.protection.HierarchyClassWriter;

import java.nio.charset.StandardCharsets;
import java.util.*;

public final class ValueProtectionTransformer {

    private static final String STR_DECODER = "$azs$sd";
    private static final String STR_DESC = "(Ljava/lang/String;I)Ljava/lang/String;";
    private static final String STR_CACHE = "$azs$sc";

    private static final String INT_DECODER = "$azs$id";
    private static final String INT_DESC = "(II)I";
    private static final String LONG_DECODER = "$azs$ld";
    private static final String LONG_DESC = "(JI)J";

    public static final class Options {
        public final boolean stringsEnabled;
        public final boolean selectiveStrings;
        public final boolean cacheStrings;
        public final List<String> excludeStringPackages;
        public final List<String> excludeStringMethods;
        public final boolean constantsEnabled;
        public final boolean integers;
        public final List<String> excludeConstantPackages;
        public final List<String> excludeConstantMethods;
        public Options(boolean stringsEnabled, boolean selectiveStrings, boolean cacheStrings,
                       List<String> excludeStringPackages, List<String> excludeStringMethods,
                       boolean constantsEnabled, boolean integers,
                       List<String> excludeConstantPackages, List<String> excludeConstantMethods) {
            this.stringsEnabled = stringsEnabled;
            this.selectiveStrings = selectiveStrings;
            this.cacheStrings = cacheStrings;
            this.excludeStringPackages = excludeStringPackages == null ? List.of() : excludeStringPackages;
            this.excludeStringMethods = excludeStringMethods == null ? List.of() : excludeStringMethods;
            this.constantsEnabled = constantsEnabled;
            this.integers = integers;
            this.excludeConstantPackages = excludeConstantPackages == null ? List.of() : excludeConstantPackages;
            this.excludeConstantMethods = excludeConstantMethods == null ? List.of() : excludeConstantMethods;
        }
    }

    public JarArchive apply(JarArchive archive, Options options, int buildKey, Random random) {
        return apply(archive, options, buildKey, random, ClassHierarchyResolver.forArchive(archive));
    }

    public JarArchive apply(JarArchive archive, Options options, int buildKey, Random random, ClassHierarchyResolver resolver) {
        boolean strings = options != null && options.stringsEnabled;
        boolean ints = options != null && options.constantsEnabled && options.integers;
        if (!strings && !ints) return archive;
        ClassHierarchyResolver hierarchy = resolver == null ? ClassHierarchyResolver.forArchive(archive) : resolver;

        List<JarEntryData> out = new ArrayList<>(archive.entries().size());
        for (JarEntryData entry : archive.entries()) {
            if (!entry.isClassFile()) {
                out.add(entry);
                continue;
            }
            try {
                out.add(transformClass(entry, options, buildKey, random, strings, ints, hierarchy));
            } catch (RuntimeException e) {
                out.add(entry);
            }
        }
        return new JarArchive(out);
    }

    private JarEntryData transformClass(JarEntryData entry,
                                         Options options,
                                         int buildKey,
                                         Random random,
                                         boolean stringsEnabled,
                                         boolean intsEnabled,
                                         ClassHierarchyResolver resolver) {
        ClassReader reader = new ClassReader(entry.bytes());
        ClassNode node = new ClassNode();
        reader.accept(node, 0);

        String dotted = node.name.replace('/', '.');
        boolean stringsExcludedClass = !stringsEnabled || excluded(dotted, options.excludeStringPackages);
        boolean intsExcludedClass = !intsEnabled || excluded(dotted, options.excludeConstantPackages);

        boolean changedStrings = false;
        boolean changedInts = false;
        boolean changedLongs = false;

        for (MethodNode method : node.methods) {
            if (method.instructions == null || method.instructions.size() == 0) continue;
            if ("<clinit>".equals(method.name) || "<init>".equals(method.name) && isSyntheticDelegate(method)) {
                // keep constructors/static initializers conservative for constant transforms
            }
            boolean skipStrings = stringsExcludedClass || excludedMethod(node.name, method, options.excludeStringMethods);
            boolean skipInts = intsExcludedClass || excludedMethod(node.name, method, options.excludeConstantMethods);

            for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; ) {
                AbstractInsnNode next = insn.getNext();
                if (!skipStrings && insn instanceof LdcInsnNode ldc && ldc.cst instanceof String original) {
                    if (shouldProtectString(original, options)) {
                        int salt = (method.name.hashCode() * 31) ^ method.desc.hashCode();
                        if (original.length() > 8) {
                            int mid = original.length() / 2;
                            String a = original.substring(0, mid);
                            String b = original.substring(mid);
                            int keyA = buildKey ^ random.nextInt() ^ salt;
                            int keyB = buildKey ^ random.nextInt() ^ (salt * 17);
                            InsnList rep = new InsnList();
                            rep.add(new TypeInsnNode(Opcodes.NEW, "java/lang/StringBuilder"));
                            rep.add(new InsnNode(Opcodes.DUP));
                            rep.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/lang/StringBuilder", "<init>", "()V", false));
                            rep.add(new LdcInsnNode(encodeString(a, keyA)));
                            rep.add(intNode(keyA));
                            rep.add(new MethodInsnNode(Opcodes.INVOKESTATIC, node.name, STR_DECODER, STR_DESC, false));
                            rep.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false));
                            rep.add(new LdcInsnNode(encodeString(b, keyB)));
                            rep.add(intNode(keyB));
                            rep.add(new MethodInsnNode(Opcodes.INVOKESTATIC, node.name, STR_DECODER, STR_DESC, false));
                            rep.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false));
                            rep.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "toString", "()Ljava/lang/String;", false));
                            method.instructions.insertBefore(ldc, rep);
                            method.instructions.remove(ldc);
                        } else {
                            int key = buildKey ^ random.nextInt() ^ salt;
                            String encoded = encodeString(original, key);
                            InsnList rep = new InsnList();
                            rep.add(new LdcInsnNode(encoded));
                            rep.add(intNode(key));
                            rep.add(new MethodInsnNode(Opcodes.INVOKESTATIC, node.name, STR_DECODER, STR_DESC, false));
                            method.instructions.insertBefore(ldc, rep);
                            method.instructions.remove(ldc);
                        }
                        changedStrings = true;
                    }
                } else if (!skipStrings && insn instanceof InvokeDynamicInsnNode indy && isStringConcat(indy)) {
                    if (replaceStringConcat(method, indy, node.name, buildKey, random)) {
                        changedStrings = true;
                    }
                } else if (!skipInts) {
                    Integer intVal = readIntConst(insn);
                    if (intVal != null && shouldProtectInt(method, insn, intVal)) {
                        int key = buildKey ^ random.nextInt() ^ method.name.hashCode();
                        int encoded = intVal ^ key;
                        InsnList rep = new InsnList();
                        rep.add(intNode(encoded));
                        rep.add(intNode(key));
                        rep.add(new MethodInsnNode(Opcodes.INVOKESTATIC, node.name, INT_DECODER, INT_DESC, false));
                        method.instructions.insertBefore(insn, rep);
                        method.instructions.remove(insn);
                        changedInts = true;
                    } else {
                        Long longVal = readLongConst(insn);
                        if (longVal != null && shouldProtectLong(method, insn, longVal)) {
                            int key = buildKey ^ random.nextInt() ^ method.name.hashCode();
                            long encoded = longVal ^ (((long) key << 32) | (key & 0xffffffffL));
                            InsnList rep = new InsnList();
                            rep.add(new LdcInsnNode(encoded));
                            rep.add(intNode(key));
                            rep.add(new MethodInsnNode(Opcodes.INVOKESTATIC, node.name, LONG_DECODER, LONG_DESC, false));
                            method.instructions.insertBefore(insn, rep);
                            method.instructions.remove(insn);
                            changedLongs = true;
                        }
                    }
                }
                insn = next;
            }
        }

        if (!changedStrings && !changedInts && !changedLongs) {
            return entry;
        }

        if (changedStrings) injectStringDecoder(node, options.cacheStrings);
        if (changedInts) injectIntDecoder(node);
        if (changedLongs) injectLongDecoder(node);

        ClassWriter writer = new HierarchyClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS, resolver);
        node.accept(writer);
        return new JarEntryData(entry.name(), writer.toByteArray(), false, entry.time());
    }

    private static boolean isSyntheticDelegate(MethodNode method) {
        return (method.access & Opcodes.ACC_SYNTHETIC) != 0 || (method.access & Opcodes.ACC_BRIDGE) != 0;
    }

    private static boolean shouldProtectString(String s, Options options) {
        if (s.isEmpty()) return false;
        if (options == null) return false;
        if (!options.selectiveStrings) return true;
        if (s.length() > 4096) return false;
        // avoid likely descriptors/internal names
        if (s.startsWith("L") && s.endsWith(";") && s.indexOf('/') > 0) return false;
        if (s.startsWith("(") && s.indexOf(')') > 0 && (s.indexOf('/') > 0 || s.indexOf(';') > 0)) return false;
        if (s.startsWith("java/") || s.startsWith("javax/") || s.startsWith("org/bukkit/") || s.startsWith("net/minecraft/")) return false;
        return true;
    }

    private static boolean shouldProtectInt(MethodNode method, AbstractInsnNode insn, int value) {
        // avoid trivial/common values that add overhead/noise
        if (value >= -1 && value <= 5) return false;
        // avoid switch case/lookup keys? those are in LookupSwitchInsnNode/TableSwitchInsnNode, not const loads
        // avoid array dimension / common boilerplate? keep conservative
        if (value == Byte.MIN_VALUE || value == Byte.MAX_VALUE || value == Short.MIN_VALUE || value == Short.MAX_VALUE) return false;
        // avoid annotation default-ish contexts not visible here; safe enough
        // avoid indexes used in very tiny methods? not necessary
        // skip if next is NEWARRAY/ANEWARRAY size of common small sizes? -1..5 handled
        AbstractInsnNode next = nextReal(insn);
        if (next != null && (next.getOpcode() == Opcodes.NEWARRAY || next instanceof TypeInsnNode t && t.getOpcode() == Opcodes.ANEWARRAY)) {
            return false;
        }
        // skip table/lookup switch payloads not represented as insns
        // skip BIPUSH/SIPUSH used as branch compare constants? still semantically fine; allow
        return true;
    }

    private static boolean shouldProtectLong(MethodNode method, AbstractInsnNode insn, long value) {
        if (value == 0L || value == 1L) return false;
        return true;
    }

    private static AbstractInsnNode nextReal(AbstractInsnNode insn) {
        AbstractInsnNode n = insn.getNext();
        while (n != null && (n instanceof LabelNode || n instanceof LineNumberNode || n instanceof FrameNode)) n = n.getNext();
        return n;
    }

    private static Integer readIntConst(AbstractInsnNode insn) {
        int op = insn.getOpcode();
        if (op == Opcodes.ICONST_M1) return -1;
        if (op >= Opcodes.ICONST_0 && op <= Opcodes.ICONST_5) return op - Opcodes.ICONST_0;
        if (insn instanceof IntInsnNode i && (op == Opcodes.BIPUSH || op == Opcodes.SIPUSH)) return i.operand;
        if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof Integer v) return v;
        return null;
    }

    private static Long readLongConst(AbstractInsnNode insn) {
        int op = insn.getOpcode();
        if (op == Opcodes.LCONST_0) return 0L;
        if (op == Opcodes.LCONST_1) return 1L;
        if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof Long v) return v;
        return null;
    }

    private static boolean excluded(String dottedClass, List<String> patterns) {
        if (patterns == null) return false;
        for (String p : patterns) {
            if (p == null || p.isBlank()) continue;
            if (matchesGlob(dottedClass, p.trim().replace('/', '.'))) return true;
        }
        return false;
    }

    private static boolean matchesGlob(String text, String pattern) {
        StringBuilder regex = new StringBuilder("^");
        int i = 0;
        while (i < pattern.length()) {
            char c = pattern.charAt(i);
            if (c == '*') {
                if (i + 1 < pattern.length() && pattern.charAt(i + 1) == '*') {
                    regex.append(".*");
                    i += 2;
                } else {
                    regex.append("[^.]*");
                    i++;
                }
            } else if (".^$+()[]{}|\\?".indexOf(c) >= 0) {
                regex.append('\\').append(c);
                i++;
            } else {
                regex.append(c);
                i++;
            }
        }
        regex.append('$');
        return text.matches(regex.toString());
    }

    private static boolean excludedMethod(String internalClass, MethodNode method, List<String> patterns) {
        if (patterns == null) return false;
        String dotted = internalClass.replace('/', '.');
        String full = dotted + "." + method.name;
        String fullDesc = full + method.desc;
        for (String p : patterns) {
            if (p == null || p.isBlank()) continue;
            String pat = p.trim();
            if (full.equals(pat) || fullDesc.equals(pat) || method.name.equals(pat)) return true;
        }
        return false;
    }

    private static AbstractInsnNode intNode(int value) {
        if (value >= -1 && value <= 5) return new InsnNode(Opcodes.ICONST_0 + value);
        if (value >= Byte.MIN_VALUE && value <= Byte.MAX_VALUE) return new IntInsnNode(Opcodes.BIPUSH, value);
        if (value >= Short.MIN_VALUE && value <= Short.MAX_VALUE) return new IntInsnNode(Opcodes.SIPUSH, value);
        return new LdcInsnNode(value);
    }

    static String encodeString(String original, int key) {
        byte[] bytes = original.getBytes(StandardCharsets.UTF_8);
        byte[] k = keyBytes(key);
        byte[] out = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) {
            out[i] = (byte) (bytes[i] ^ k[i % k.length] ^ (i * 31));
        }
        return Base64.getEncoder().encodeToString(out);
    }

    static String decodeString(String encoded, int key) {
        byte[] bytes = Base64.getDecoder().decode(encoded);
        byte[] k = keyBytes(key);
        byte[] out = new byte[bytes.length];
        for (int i = 0; i < bytes.length; i++) {
            out[i] = (byte) (bytes[i] ^ k[i % k.length] ^ (i * 31));
        }
        return new String(out, StandardCharsets.UTF_8);
    }

    private static byte[] keyBytes(int key) {
        return new byte[] {
                (byte) (key >>> 24), (byte) (key >>> 16), (byte) (key >>> 8), (byte) key,
                (byte) (key * 1103515245 + 12345), (byte) (key ^ 0x5A), (byte) (key >>> 3), (byte) (~key)
        };
    }

    private void injectStringDecoder(ClassNode node, boolean caching) {
        for (MethodNode m : node.methods) {
            if (STR_DECODER.equals(m.name) && STR_DESC.equals(m.desc)) return;
        }
        if (caching) {
            node.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL | Opcodes.ACC_SYNTHETIC,
                    STR_CACHE, "Ljava/util/concurrent/ConcurrentHashMap;", "Ljava/util/concurrent/ConcurrentHashMap<Ljava/lang/String;Ljava/lang/String;>;", null));
            injectCacheInit(node);
        }
        MethodNode mn = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
                STR_DECODER, STR_DESC, null, null);
        InsnList il = mn.instructions;
        LabelNode noCache = new LabelNode();

        if (caching) {
            il.add(new TypeInsnNode(Opcodes.NEW, "java/lang/StringBuilder"));
            il.add(new InsnNode(Opcodes.DUP));
            il.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/lang/StringBuilder", "<init>", "()V", false));
            il.add(new VarInsnNode(Opcodes.ALOAD, 0));
            il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false));
            il.add(new LdcInsnNode("#"));
            il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false));
            il.add(new VarInsnNode(Opcodes.ILOAD, 1));
            il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(I)Ljava/lang/StringBuilder;", false));
            il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "toString", "()Ljava/lang/String;", false));
            il.add(new VarInsnNode(Opcodes.ASTORE, 2));
            il.add(new FieldInsnNode(Opcodes.GETSTATIC, node.name, STR_CACHE, "Ljava/util/concurrent/ConcurrentHashMap;"));
            il.add(new VarInsnNode(Opcodes.ALOAD, 2));
            il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/util/concurrent/ConcurrentHashMap", "get", "(Ljava/lang/Object;)Ljava/lang/Object;", false));
            il.add(new VarInsnNode(Opcodes.ASTORE, 3));
            il.add(new VarInsnNode(Opcodes.ALOAD, 3));
            il.add(new JumpInsnNode(Opcodes.IFNULL, noCache));
            il.add(new VarInsnNode(Opcodes.ALOAD, 3));
            il.add(new TypeInsnNode(Opcodes.CHECKCAST, "java/lang/String"));
            il.add(new InsnNode(Opcodes.ARETURN));
            il.add(noCache);
        }

        // byte[] bytes = Base64.getDecoder().decode(encoded)
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "java/util/Base64", "getDecoder", "()Ljava/util/Base64$Decoder;", false));
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/util/Base64$Decoder", "decode", "(Ljava/lang/String;)[B", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, caching ? 4 : 2));

        // key bytes
        il.add(intNode(8));
        il.add(new IntInsnNode(Opcodes.NEWARRAY, Opcodes.T_BYTE));
        il.add(new VarInsnNode(Opcodes.ASTORE, caching ? 5 : 3));
        for (int i = 0; i < 8; i++) {
            il.add(new VarInsnNode(Opcodes.ALOAD, caching ? 5 : 3));
            il.add(intNode(i));
            il.add(keyByteExpr(i));
            il.add(new InsnNode(Opcodes.I2B));
            il.add(new InsnNode(Opcodes.BASTORE));
        }

        // out array
        il.add(new VarInsnNode(Opcodes.ALOAD, caching ? 4 : 2));
        il.add(new InsnNode(Opcodes.ARRAYLENGTH));
        il.add(new IntInsnNode(Opcodes.NEWARRAY, Opcodes.T_BYTE));
        il.add(new VarInsnNode(Opcodes.ASTORE, caching ? 6 : 4));

        int idx = caching ? 7 : 5;
        LabelNode loopStart = new LabelNode();
        LabelNode loopEnd = new LabelNode();
        il.add(new InsnNode(Opcodes.ICONST_0));
        il.add(new VarInsnNode(Opcodes.ISTORE, idx));
        il.add(loopStart);
        il.add(new VarInsnNode(Opcodes.ILOAD, idx));
        il.add(new VarInsnNode(Opcodes.ALOAD, caching ? 4 : 2));
        il.add(new InsnNode(Opcodes.ARRAYLENGTH));
        il.add(new JumpInsnNode(Opcodes.IF_ICMPGE, loopEnd));

        il.add(new VarInsnNode(Opcodes.ALOAD, caching ? 6 : 4));
        il.add(new VarInsnNode(Opcodes.ILOAD, idx));
        il.add(new VarInsnNode(Opcodes.ALOAD, caching ? 4 : 2));
        il.add(new VarInsnNode(Opcodes.ILOAD, idx));
        il.add(new InsnNode(Opcodes.BALOAD));
        il.add(new VarInsnNode(Opcodes.ALOAD, caching ? 5 : 3));
        il.add(new VarInsnNode(Opcodes.ILOAD, idx));
        il.add(intNode(8));
        il.add(new InsnNode(Opcodes.IREM));
        il.add(new InsnNode(Opcodes.BALOAD));
        il.add(new InsnNode(Opcodes.IXOR));
        il.add(new VarInsnNode(Opcodes.ILOAD, idx));
        il.add(intNode(31));
        il.add(new InsnNode(Opcodes.IMUL));
        il.add(new InsnNode(Opcodes.IXOR));
        il.add(new InsnNode(Opcodes.I2B));
        il.add(new InsnNode(Opcodes.BASTORE));

        il.add(new IincInsnNode(idx, 1));
        il.add(new JumpInsnNode(Opcodes.GOTO, loopStart));
        il.add(loopEnd);

        il.add(new TypeInsnNode(Opcodes.NEW, "java/lang/String"));
        il.add(new InsnNode(Opcodes.DUP));
        il.add(new VarInsnNode(Opcodes.ALOAD, caching ? 6 : 4));
        il.add(new FieldInsnNode(Opcodes.GETSTATIC, "java/nio/charset/StandardCharsets", "UTF_8", "Ljava/nio/charset/Charset;"));
        il.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/lang/String", "<init>", "([BLjava/nio/charset/Charset;)V", false));
        il.add(new VarInsnNode(Opcodes.ASTORE, caching ? 8 : 6));

        if (caching) {
            il.add(new FieldInsnNode(Opcodes.GETSTATIC, node.name, STR_CACHE, "Ljava/util/concurrent/ConcurrentHashMap;"));
            il.add(new VarInsnNode(Opcodes.ALOAD, 2));
            il.add(new VarInsnNode(Opcodes.ALOAD, 8));
            il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/util/concurrent/ConcurrentHashMap", "putIfAbsent", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;", false));
            il.add(new InsnNode(Opcodes.POP));
            il.add(new VarInsnNode(Opcodes.ALOAD, 8));
        } else {
            il.add(new VarInsnNode(Opcodes.ALOAD, 6));
        }
        il.add(new InsnNode(Opcodes.ARETURN));
        mn.maxStack = 8;
        mn.maxLocals = caching ? 9 : 7;
        node.methods.add(mn);
    }

    private static boolean isStringConcat(InvokeDynamicInsnNode indy) {
        if (indy.bsm == null) return false;
        if (!"java/lang/invoke/StringConcatFactory".equals(indy.bsm.getOwner())) return false;
        return "makeConcatWithConstants".equals(indy.name) || "makeConcat".equals(indy.name);
    }

    private static boolean replaceStringConcat(MethodNode method, InvokeDynamicInsnNode indy, String owner, int buildKey, Random random) {
        org.objectweb.asm.Type[] argTypes = org.objectweb.asm.Type.getArgumentTypes(indy.desc);
        String recipe;
        Object[] bsmArgs = indy.bsmArgs == null ? new Object[0] : indy.bsmArgs;
        int nextConst = 1;
        if ("makeConcatWithConstants".equals(indy.name)) {
            if (bsmArgs.length == 0 || !(bsmArgs[0] instanceof String)) return false;
            recipe = (String) bsmArgs[0];
        } else {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < argTypes.length; i++) sb.append('\u0001');
            recipe = sb.toString();
            nextConst = 0;
        }

        int baseLocal = method.maxLocals;
        int[] locals = new int[argTypes.length];
        int cursor = baseLocal;
        for (int i = 0; i < argTypes.length; i++) {
            locals[i] = cursor;
            cursor += argTypes[i].getSize();
        }
        method.maxLocals = cursor;

        InsnList rep = new InsnList();
        for (int i = argTypes.length - 1; i >= 0; i--) {
            rep.add(new VarInsnNode(argTypes[i].getOpcode(Opcodes.ISTORE), locals[i]));
        }

        rep.add(new TypeInsnNode(Opcodes.NEW, "java/lang/StringBuilder"));
        rep.add(new InsnNode(Opcodes.DUP));
        rep.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/lang/StringBuilder", "<init>", "()V", false));

        int argIndex = 0;
        int constIndex = nextConst;
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < recipe.length(); i++) {
            char c = recipe.charAt(i);
            if (c == '\u0001') {
                flushText(rep, text, owner, buildKey, random);
                if (argIndex >= argTypes.length) return false;
                appendArg(rep, argTypes[argIndex], locals[argIndex]);
                argIndex++;
            } else if (c == '\u0002') {
                flushText(rep, text, owner, buildKey, random);
                if (constIndex >= bsmArgs.length) return false;
                appendConst(rep, bsmArgs[constIndex++]);
            } else {
                text.append(c);
            }
        }
        flushText(rep, text, owner, buildKey, random);
        if (argIndex != argTypes.length) return false;

        rep.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "toString", "()Ljava/lang/String;", false));

        method.instructions.insertBefore(indy, rep);
        method.instructions.remove(indy);
        return true;
    }

    private static void flushText(InsnList rep, StringBuilder text, String owner, int buildKey, Random random) {
        if (text.length() == 0) return;
        String original = text.toString();
        int key = buildKey ^ random.nextInt();
        rep.add(new LdcInsnNode(encodeString(original, key)));
        rep.add(intNode(key));
        rep.add(new MethodInsnNode(Opcodes.INVOKESTATIC, owner, STR_DECODER, STR_DESC, false));
        rep.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false));
        text.setLength(0);
    }

    private static void appendArg(InsnList rep, org.objectweb.asm.Type type, int local) {
        rep.add(new VarInsnNode(type.getOpcode(Opcodes.ILOAD), local));
        String desc;
        switch (type.getSort()) {
            case org.objectweb.asm.Type.BOOLEAN, org.objectweb.asm.Type.BYTE, org.objectweb.asm.Type.SHORT, org.objectweb.asm.Type.CHAR, org.objectweb.asm.Type.INT -> desc = "(I)Ljava/lang/StringBuilder;";
            case org.objectweb.asm.Type.LONG -> desc = "(J)Ljava/lang/StringBuilder;";
            case org.objectweb.asm.Type.FLOAT -> desc = "(F)Ljava/lang/StringBuilder;";
            case org.objectweb.asm.Type.DOUBLE -> desc = "(D)Ljava/lang/StringBuilder;";
            case org.objectweb.asm.Type.ARRAY, org.objectweb.asm.Type.OBJECT -> desc = "(Ljava/lang/Object;)Ljava/lang/StringBuilder;";
            default -> desc = "(Ljava/lang/Object;)Ljava/lang/StringBuilder;";
        }
        rep.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", desc, false));
    }

    private static void appendConst(InsnList rep, Object cst) {
        if (cst instanceof String s) {
            rep.add(new LdcInsnNode(s));
            rep.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false));
        } else if (cst instanceof Integer || cst instanceof Long || cst instanceof Float || cst instanceof Double) {
            rep.add(new LdcInsnNode(cst));
            String desc = cst instanceof Long ? "(J)Ljava/lang/StringBuilder;" : cst instanceof Float ? "(F)Ljava/lang/StringBuilder;" : cst instanceof Double ? "(D)Ljava/lang/StringBuilder;" : "(I)Ljava/lang/StringBuilder;";
            rep.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", desc, false));
        } else {
            rep.add(new LdcInsnNode(String.valueOf(cst)));
            rep.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(Ljava/lang/String;)Ljava/lang/StringBuilder;", false));
        }
    }

    private static InsnList keyByteExpr(int i) {
        InsnList il = new InsnList();
        switch (i) {
            case 0 -> { il.add(new VarInsnNode(Opcodes.ILOAD, 1)); il.add(intNode(24)); il.add(new InsnNode(Opcodes.IUSHR)); }
            case 1 -> { il.add(new VarInsnNode(Opcodes.ILOAD, 1)); il.add(intNode(16)); il.add(new InsnNode(Opcodes.IUSHR)); }
            case 2 -> { il.add(new VarInsnNode(Opcodes.ILOAD, 1)); il.add(intNode(8)); il.add(new InsnNode(Opcodes.IUSHR)); }
            case 3 -> il.add(new VarInsnNode(Opcodes.ILOAD, 1));
            case 4 -> { il.add(new VarInsnNode(Opcodes.ILOAD, 1)); il.add(new LdcInsnNode(1103515245)); il.add(new InsnNode(Opcodes.IMUL)); il.add(new LdcInsnNode(12345)); il.add(new InsnNode(Opcodes.IADD)); }
            case 5 -> { il.add(new VarInsnNode(Opcodes.ILOAD, 1)); il.add(intNode(0x5A)); il.add(new InsnNode(Opcodes.IXOR)); }
            case 6 -> { il.add(new VarInsnNode(Opcodes.ILOAD, 1)); il.add(intNode(3)); il.add(new InsnNode(Opcodes.IUSHR)); }
            case 7 -> { il.add(new VarInsnNode(Opcodes.ILOAD, 1)); il.add(intNode(-1)); il.add(new InsnNode(Opcodes.IXOR)); }
            default -> il.add(new InsnNode(Opcodes.ICONST_0));
        }
        return il;
    }

    private void injectCacheInit(ClassNode node) {
        MethodNode clinit = null;
        for (MethodNode m : node.methods) {
            if ("<clinit>".equals(m.name)) { clinit = m; break; }
        }
        InsnList init = new InsnList();
        init.add(new TypeInsnNode(Opcodes.NEW, "java/util/concurrent/ConcurrentHashMap"));
        init.add(new InsnNode(Opcodes.DUP));
        init.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "java/util/concurrent/ConcurrentHashMap", "<init>", "()V", false));
        init.add(new FieldInsnNode(Opcodes.PUTSTATIC, node.name, STR_CACHE, "Ljava/util/concurrent/ConcurrentHashMap;"));
        if (clinit == null) {
            clinit = new MethodNode(Opcodes.ACC_STATIC, "<clinit>", "()V", null, null);
            clinit.instructions.add(init);
            clinit.instructions.add(new InsnNode(Opcodes.RETURN));
            clinit.maxStack = 2;
            clinit.maxLocals = 0;
            node.methods.add(clinit);
        } else {
            AbstractInsnNode insertBefore = clinit.instructions.getFirst();
            while (insertBefore != null && (insertBefore instanceof LabelNode || insertBefore instanceof LineNumberNode || insertBefore instanceof FrameNode)) {
                insertBefore = insertBefore.getNext();
            }
            if (insertBefore != null) {
                clinit.instructions.insertBefore(insertBefore, init);
            } else {
                clinit.instructions.insert(init);
            }
        }
    }

    private void injectIntDecoder(ClassNode node) {
        for (MethodNode m : node.methods) {
            if (INT_DECODER.equals(m.name) && INT_DESC.equals(m.desc)) return;
        }
        MethodNode mn = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
                INT_DECODER, INT_DESC, null, null);
        InsnList il = mn.instructions;
        il.add(new VarInsnNode(Opcodes.ILOAD, 0));
        il.add(new VarInsnNode(Opcodes.ILOAD, 1));
        il.add(new InsnNode(Opcodes.IXOR));
        il.add(new InsnNode(Opcodes.IRETURN));
        mn.maxStack = 2;
        mn.maxLocals = 2;
        node.methods.add(mn);
    }

    private void injectLongDecoder(ClassNode node) {
        for (MethodNode m : node.methods) {
            if (LONG_DECODER.equals(m.name) && LONG_DESC.equals(m.desc)) return;
        }
        // (value, keyInt) -> value ^ ((long)key << 32 | (key & 0xffffffffL))
        MethodNode mn = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC,
                LONG_DECODER, LONG_DESC, null, null);
        InsnList il = mn.instructions;
        il.add(new VarInsnNode(Opcodes.LLOAD, 0));
        il.add(new VarInsnNode(Opcodes.ILOAD, 2));
        il.add(new InsnNode(Opcodes.I2L));
        il.add(intNode(32));
        il.add(new InsnNode(Opcodes.LSHL));
        il.add(new VarInsnNode(Opcodes.ILOAD, 2));
        il.add(new InsnNode(Opcodes.I2L));
        il.add(new LdcInsnNode(0xffffffffL));
        il.add(new InsnNode(Opcodes.LAND));
        il.add(new InsnNode(Opcodes.LOR));
        il.add(new InsnNode(Opcodes.LXOR));
        il.add(new InsnNode(Opcodes.LRETURN));
        mn.maxStack = 6;
        mn.maxLocals = 3;
        node.methods.add(mn);
    }
}
