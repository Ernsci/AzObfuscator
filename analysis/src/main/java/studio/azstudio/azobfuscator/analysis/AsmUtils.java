package studio.azstudio.azobfuscator.analysis;

import org.objectweb.asm.Type;

import java.util.LinkedHashSet;
import java.util.Set;

public final class AsmUtils {
    private AsmUtils() {}

    public static Set<String> referencedInternalNames(String descriptor) {
        Set<String> out = new LinkedHashSet<>();
        if (descriptor == null || descriptor.isBlank()) return out;
        try {
            if (descriptor.startsWith("(")) {
                Type method = Type.getMethodType(descriptor);
                for (Type arg : method.getArgumentTypes()) addType(arg, out);
                addType(method.getReturnType(), out);
            } else {
                addType(Type.getType(descriptor), out);
            }
        } catch (Exception ignored) {
            // Unknown/unsupported descriptor form; preserve by caller.
        }
        return out;
    }

    private static void addType(Type type, Set<String> out) {
        if (type == null) return;
        if (type.getSort() == Type.ARRAY) {
            addType(type.getElementType(), out);
            return;
        }
        if (type.getSort() == Type.OBJECT) {
            out.add(type.getInternalName());
        }
    }
}
