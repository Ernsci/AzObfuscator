package studio.azstudio.azobfuscator.protection;

import org.objectweb.asm.ClassWriter;

public final class HierarchyClassWriter extends ClassWriter {

    private final ClassHierarchyResolver resolver;

    public HierarchyClassWriter(int flags, ClassHierarchyResolver resolver) {
        super(flags);
        this.resolver = resolver;
    }

    @Override
    protected String getCommonSuperClass(String type1, String type2) {
        if (resolver != null) {
            return resolver.getCommonSuperClass(type1, type2);
        }
        try {
            return super.getCommonSuperClass(type1, type2);
        } catch (Throwable ignored) {
            return "java/lang/Object";
        }
    }
}
