package studio.azstudio.azobfuscator.mapping;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MappingValidatorTest {

    @Test
    void acceptsValidMappings() {
        MappingRegistry registry = new MappingRegistry();
        registry.mapClass("com/example/A", "a/a");
        registry.mapMethod("com/example/A.run()V", "a");
        registry.mapField("com/example/A.x:I", "b");
        assertTrue(MappingValidator.validate(registry).isEmpty());
    }

    @Test
    void detectsClassTargetCollision() {
        MappingRegistry registry = new MappingRegistry();
        registry.mapClass("com/example/A", "a/a");
        registry.mapClass("com/example/B", "a/a");
        assertFalse(MappingValidator.validate(registry).isEmpty());
    }
}
