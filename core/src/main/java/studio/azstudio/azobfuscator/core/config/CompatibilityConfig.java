package studio.azstudio.azobfuscator.core.config;

import java.util.ArrayList;
import java.util.List;

public class CompatibilityConfig {
    public boolean preserveMainClass = true;
    public boolean preserveReflection = true;
    public boolean preserveResources = true;
    public boolean preservePublicApi = true;
    public boolean preserveServiceLoader = true;
    public List<String> classpath = new ArrayList<>();
}
