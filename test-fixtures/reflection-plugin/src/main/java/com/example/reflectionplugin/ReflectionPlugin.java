package com.example.reflectionplugin;

public class ReflectionPlugin {

    public void onEnable() {
        // no-op
    }

    public void onDisable() {
        // no-op
    }

    public Object callByReflection(String className) throws Exception {
        Class<?> cls = Class.forName(className);
        Object instance = cls.getDeclaredConstructor().newInstance();
        return cls.getDeclaredMethod("run").invoke(instance);
    }
}
