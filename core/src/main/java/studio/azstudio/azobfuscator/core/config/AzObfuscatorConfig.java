package studio.azstudio.azobfuscator.core.config;

public class AzObfuscatorConfig {
    public ProjectConfig project = new ProjectConfig();
    public InputConfig input = new InputConfig();
    public OutputConfig output = new OutputConfig();
    public JavaConfig java = new JavaConfig();
    public ProfileConfig profile = new ProfileConfig();
    public ProtectionConfig protection = new ProtectionConfig();
    public CompatibilityConfig compatibility = new CompatibilityConfig();
    public DependenciesConfig dependencies = new DependenciesConfig();
    public PerformanceConfig performance = new PerformanceConfig();
    public SignatureConfig signatures = new SignatureConfig();
    public VerificationConfig verification = new VerificationConfig();
    public ReportingConfig reporting = new ReportingConfig();

    public static AzObfuscatorConfig defaults() {
        return new AzObfuscatorConfig();
    }
}
