# Transformations

AzObfuscator applies only implemented, configured transformations.

## Symbol renaming (Phase 3)
- Renames eligible class/method/field symbols using a central mapping registry.
- Inheritance-aware method grouping; external/non-JDK hierarchy cases are conservative.
- Updates bytecode references/descriptors and safe metadata/service-loader entries.
- Exports mappings outside the JAR (`az-mappings.map`).

## String protection (Phase 4)
- Replaces eligible LDC string constants with encoded values and a per-class decoder method.
- Per-build random key material; optional caching.
- Selective mode skips empty/very large/descriptor/internal-name-like strings.
- Limitation: Java 9+ `StringConcatFactory` bootstrap recipe strings are not rewritten by this pass.

## Constant protection (Phase 4)
- Encodes eligible integer/long instruction constants and decodes at runtime.
- Skips trivial/common sentinel values and array-size contexts.
- Preserves runtime semantics.

## Metadata cleanup (Phase 5)
- Optional removal of SourceFile/source debug, local variable tables, line numbers.
- Preserves annotations/signatures by default.

## Control flow (Phase 5, opt-in)
- Disabled by default.
- Light opaque-predicate dead-branch injection for eligible methods only.
- Skips abstract/native/bridge/synchronized methods, `<init>`/`<clinit>`, and methods with try/catch blocks.

## Integrity/reporting (Phase 5)
- JSON report (`az-report.json`) with real archive/analysis/mapping stats.
- Optional integrity manifest (`az-integrity.json`) with SHA-256 entry hashes.
- No destructive anti-debugging behavior.
