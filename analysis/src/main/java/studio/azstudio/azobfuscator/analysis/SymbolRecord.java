package studio.azstudio.azobfuscator.analysis;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

public final class SymbolRecord {
    private final SymbolKind kind;
    private final String owner;
    private final String name;
    private final String descriptor;
    private final int access;
    private SafetyClassification classification;
    private final Set<String> reasons = new LinkedHashSet<>();

    public SymbolRecord(SymbolKind kind, String owner, String name, String descriptor, int access, SafetyClassification classification) {
        this.kind = Objects.requireNonNull(kind);
        this.owner = Objects.requireNonNull(owner);
        this.name = Objects.requireNonNull(name);
        this.descriptor = descriptor;
        this.access = access;
        this.classification = Objects.requireNonNull(classification);
    }

    public SymbolKind kind() { return kind; }
    public String owner() { return owner; }
    public String name() { return name; }
    public String descriptor() { return descriptor; }
    public int access() { return access; }
    public SafetyClassification classification() { return classification; }
    public Set<String> reasons() { return Collections.unmodifiableSet(reasons); }

    public void mark(SafetyClassification newClassification, String reason) {
        if (newClassification == SafetyClassification.PRESERVE) {
            this.classification = SafetyClassification.PRESERVE;
        } else if (newClassification == SafetyClassification.CAUTION && this.classification == SafetyClassification.SAFE) {
            this.classification = SafetyClassification.CAUTION;
        }
        if (reason != null && !reason.isBlank()) {
            reasons.add(reason);
        }
    }

    public String id() {
        return kind + ":" + owner + "." + name + (descriptor == null ? "" : descriptor);
    }
}
