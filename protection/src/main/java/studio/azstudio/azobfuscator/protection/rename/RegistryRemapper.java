package studio.azstudio.azobfuscator.protection.rename;

import org.objectweb.asm.commons.Remapper;
import studio.azstudio.azobfuscator.mapping.MappingRegistry;

public final class RegistryRemapper extends Remapper {
    private final MappingRegistry registry;

    public RegistryRemapper(MappingRegistry registry) {
        this.registry = registry;
    }

    @Override
    public String map(String internalName) {
        return registry.mapClassName(internalName);
    }

    @Override
    public String mapMethodName(String owner, String name, String descriptor) {
        if (name.startsWith("<")) return name;
        String key = MappingRegistry.methodKey(owner, name, descriptor);
        return registry.mapMethodName(key, name);
    }

    @Override
    public String mapFieldName(String owner, String name, String descriptor) {
        String key = MappingRegistry.fieldKey(owner, name, descriptor);
        return registry.mapFieldName(key, name);
    }

    @Override
    public String mapRecordComponentName(String owner, String name, String descriptor) {
        String key = MappingRegistry.fieldKey(owner, name, descriptor);
        return registry.mapFieldName(key, name);
    }
}
