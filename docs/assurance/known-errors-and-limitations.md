# Known Errors and Limitations

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-KEL-001 |
| Revision | 0.1 |
| Status | Baseline inventory; project update required |
| Owner | TBD |
| Approver | TBD |

## Purpose

Make current capability limits visible for tool-use and qualification decisions.

## Scope

Evidence-observable limitations of version `0.1.1`
repository behavior. This is not a claim that the list is exhaustive; project
issue data and release-specific investigation are required.

## Roles, inputs, and outputs

Tool owner [TBD] updates errors, QA/verifier [TBD] assesses impact, and
applicant [TBD] accepts or rejects use. Inputs are tests, defects, source
review, release notes, and project operation. Output is a dispositioned error
list and change trigger.

## Known limitations

| ID | Limitation | Impact/workaround | Classification |
|---|---|---|---|
| KEL-001 | Java PSI and lexical Rust/C/C++ source are scanned; Kotlin and unsupported C/C++ constructs are not. Rust and C/C++ support require their optional host language modules. | Use a different/tool-specific analyzer or external trace evidence for excluded constructs. | Scope |
| KEL-002 | Generated classes named/annotated as generated and common synthetic methods are omitted; other generated forms may require review. | Confirm scan coverage against project inventory. | Detection |
| KEL-003 | Scan defaults exclude private members, test classes, and fields unless selected. | Record and review scan scope in every report. | Configuration |
| KEL-004 | URL support is limited to recognized HTTPS Jira browse/project issue paths; the tool does not fetch requirement content or status. | Validate external records separately. | Interface |
| KEL-005 | Readiness/traceability percentages summarize identifier/link state and policy gaps, not correctness/completeness/compliance. | Do not use as a certification metric. | Interpretation |
| KEL-006 | Classification labels are supplied/selected externally; the tool does not derive or translate safety classifications. | Confirm approved taxonomy and meaning. | Interpretation |
| KEL-007 | Local HMAC baseline trust does not transfer to another IDE trust store and is not a signature or immutable audit record. | Use controlled artifact retention and independent hashes. | Evidence |
| KEL-008 | Baseline fingerprints cover trace metadata, not target source body behavior or every source dependency. | Keep target verification independent. | Coverage |
| KEL-009 | JSON exports can be intentionally filtered at artifact level while retaining full-project matrix references. | Interpret summary artifact count and full matrix separately. | Data |
| KEL-010 | The verifier checks internal report consistency and policy issues, not truth of requirement links, rationale, or implementation. | Perform independent engineering review. | Verification |
| KEL-011 | CI currently tests/builds/verifies the plugin and uploads artifacts; it does not call `verifyTraceEvidence` on a project export. | Add project-approved evidence step and gate before relying on it. | Pipeline |
| KEL-012 | The public release publishes only the plugin ZIP; examples, verifier, annotations, and verification evidence remain engineering artifacts. | Retain internal evidence separately from the end-user download. | Release |
| KEL-013 | UI exports and settings depend on IDE version/PSI behavior; repository verification targets IntelliJ IDEA Community 2025.1.4.1, RustRover 2025.1.6, and CLion 2025.3.1. CLion 2026.3.2.1 was additionally installed and smoke-run for the 0.1.0 implementation. | Reverify any supported-host change and retain smoke-test evidence. | Environment |
| KEL-014 | No runtime, target compiler, multicore, timing, memory, or interference analysis is performed. | Obtain target-specific evidence. | Assurance boundary |
| KEL-015 | Rust markers are read lexically: macros are not expanded, `cfg` predicates are not evaluated, and `#[path]` modules are not followed, so macro-generated items and markers are not traced and inactive `cfg` variants are reported. Markers inside a macro invocation or `cfg_attr`, and on items in `const` initializers, fields, variants, statements, or expressions are reported by the inspection rather than traced. | Keep traced Rust items and markers in literal source; review inspection warnings and `cfg` variants in the export. | Detection |
| KEL-016 | Rust element names derive from the nearest Cargo `[package] name` and file layout; `[lib] name`, `#[path]`, and re-exports are not resolved, and same-named `cfg` variants receive a suffix. | Use names consistently within a baseline; review renames as changed traces. | Data |
| KEL-017 | Only `#[requirements(...)]` is checked by the compiler; the doc-comment form is checked only by the IDE inspection. | Prefer the attribute where a dependency is acceptable; review inspection results. | Detection |
| KEL-018 | The Rust type gutter aggregates coverage and classification only from public, non-test `impl` methods in the same file and module; `impl` blocks in other files or modules are not included, whereas the Java class gutter aggregates every non-private method declared in the class. | Review the type's methods in the QVLx Trace matrix, which lists every traced method. | Presentation |
| KEL-019 | Java local and anonymous classes are named like javac (`Outer$1Local`, `Outer$1`) by counting them in source order per enclosing class; the number can differ from the compiled class file when such a class is declared in a lambda or in another anonymous class's constructor arguments, and adding one renumbers later ones. | Review renames as changed traces in baseline comparison; prefer named member classes for traced code. | Data |
| KEL-020 | C/C++ source is read lexically. Macros are not expanded, preprocessor conditions are not evaluated, and all literal branches are scanned. | Keep markers and declarations visible in source and review conditional variants. | Detection |
| KEL-021 | C/C++ overload and declaration identity is source-derived; semantic types, conversion equivalence, implicit declarations, export macros, and templates can be ambiguous. | Review names and baseline drift after parser-ambiguous edits. | Data |
| KEL-022 | Header/source merging uses qualified lexical names and normalized parameter text; it cannot follow includes or resolve language linkage, translation-unit aliases, or semantic overrides. | Keep declaration and definition spellings consistent and review duplicates. | Data |
| KEL-023 | `.h` files are parsed as the common C/C++ lexical subset; language mode and ambiguous plain-C versus C++ constructs are not inferred. | Use unambiguous declarations and inspect parser warnings. | Detection |
| KEL-024 | CLion C/C++ editor annotations use the Nova `C++` language registration; release support is bounded by verified hosts and retained smoke evidence. | Run the documented CLion Nova checklist when accepting a new CLion release line. | Environment |

## Applicability and acceptance criteria

For each error, record exact tool version, reproduction/trigger, safety/use
impact, detection, workaround, status, release restriction, owner, and accepted
disposition. A project may rely on the tool only after these entries are
reviewed and included in risk/qualification decisions.

## Records

Issue links, reproduction logs, change/deviation decisions, release notes,
qualified version limits, verifier evidence, applicant disposition, and
reverification triggers. Reassess at every source, dependency, IDE, schema, or
workflow baseline change.
