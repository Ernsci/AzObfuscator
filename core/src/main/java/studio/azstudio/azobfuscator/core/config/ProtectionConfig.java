package studio.azstudio.azobfuscator.core.config;

public class ProtectionConfig {
    public RenamingConfig renaming = new RenamingConfig();
    public StringProtectionConfig strings = new StringProtectionConfig();
    public ConstantProtectionConfig constants = new ConstantProtectionConfig();
    public ControlFlowConfig controlFlow = new ControlFlowConfig();
    public ReferenceConfig references = new ReferenceConfig();
    public KeepConfig keep = new KeepConfig();
    public MetadataConfig metadata = new MetadataConfig();
    public ShrinkConfig shrink = new ShrinkConfig();
    public IntegrityConfig integrity = new IntegrityConfig();

    public static class RenamingConfig {
        public boolean enabled = true;
        public boolean classes = true;
        public boolean methods = true;
        public boolean fields = true;
        public boolean packages = true;
    }

    public static class StringProtectionConfig {
        public boolean enabled = true;
        public boolean selective = true;
        public boolean caching = true;
        public java.util.List<String> excludePackages = new java.util.ArrayList<>();
        public java.util.List<String> excludeMethods = new java.util.ArrayList<>();
    }

    public static class ConstantProtectionConfig {
        public boolean enabled = true;
        public boolean integers = true;
        public java.util.List<String> excludePackages = new java.util.ArrayList<>();
        public java.util.List<String> excludeMethods = new java.util.ArrayList<>();
    }

    public static class ControlFlowConfig {
        public boolean enabled = false;
        public boolean light = true;
    }

    public static class ReferenceConfig {
        public boolean enabled = false;
        public boolean indirection = true;
    }

    public static class KeepConfig {
        public java.util.List<String> classes = new java.util.ArrayList<>();
        public java.util.List<String> methods = new java.util.ArrayList<>();
        public java.util.List<String> annotations = new java.util.ArrayList<>();
    }

    public static class MetadataConfig {
        public boolean removeSourceFile = true;
        public boolean removeLocalVariables = true;
        public boolean removeLineNumbers = false;
        public boolean preserveAnnotations = true;
        public boolean preserveSignatures = true;
    }

    public static class ShrinkConfig {
        public boolean enabled = false;
        public int compressionLevel = 9;
        public boolean removeUnusedClasses = true;
        public boolean stripMetadataFiles = true;
        public java.util.List<String> keepNativePlatforms = new java.util.ArrayList<>();
    }

    public static class IntegrityConfig {
        public boolean enabled = false;
        public boolean manifest = true;
        public boolean hash = true;
        public String buildId = "";
    }
}