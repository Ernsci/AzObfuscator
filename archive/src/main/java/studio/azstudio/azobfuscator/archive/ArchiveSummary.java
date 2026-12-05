package studio.azstudio.azobfuscator.archive;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

public final class ArchiveSummary {
    private final int totalEntries;
    private final int classFiles;
    private final int resourceFiles;
    private final Set<String> javaVersions;
    private final boolean pluginYaml;
    private final boolean paperPluginYaml;
    private final String mainClass;
    private final boolean signed;

    public ArchiveSummary(int totalEntries, int classFiles, int resourceFiles, Set<String> javaVersions,
                          boolean pluginYaml, boolean paperPluginYaml, String mainClass, boolean signed) {
        this.totalEntries = totalEntries;
        this.classFiles = classFiles;
        this.resourceFiles = resourceFiles;
        this.javaVersions = Collections.unmodifiableSet(new LinkedHashSet<>(javaVersions));
        this.pluginYaml = pluginYaml;
        this.paperPluginYaml = paperPluginYaml;
        this.mainClass = mainClass;
        this.signed = signed;
    }

    public int totalEntries() { return totalEntries; }
    public int classFiles() { return classFiles; }
    public int resourceFiles() { return resourceFiles; }
    public Set<String> javaVersions() { return javaVersions; }
    public boolean pluginYaml() { return pluginYaml; }
    public boolean paperPluginYaml() { return paperPluginYaml; }
    public String mainClass() { return mainClass; }
    public boolean signed() { return signed; }
}
