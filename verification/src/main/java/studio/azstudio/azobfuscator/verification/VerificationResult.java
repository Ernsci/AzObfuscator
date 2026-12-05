package studio.azstudio.azobfuscator.verification;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class VerificationResult {

    private final List<String> errors;
    private final List<String> warnings;

    public VerificationResult(List<String> errors, List<String> warnings) {
        this.errors = Collections.unmodifiableList(new ArrayList<>(errors));
        this.warnings = Collections.unmodifiableList(new ArrayList<>(warnings));
    }

    public static VerificationResult ok() {
        return new VerificationResult(List.of(), List.of());
    }

    public boolean success() {
        return errors.isEmpty();
    }

    public List<String> errors() {
        return errors;
    }

    public List<String> warnings() {
        return warnings;
    }
}
