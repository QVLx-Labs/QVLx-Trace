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

Evidence-observable limitations of version `0.1.0-alpha.2`/current unreleased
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
| KEL-001 | Java PSI and lexical Rust source only; Kotlin/C/C++ target code is not scanned. Rust scanning requires RustRover or an IDE with the Rust plugin. | Use a different/tool-specific analyzer or external trace evidence. | Scope |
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
| KEL-013 | UI exports and settings depend on IDE version/PSI behavior; only declared platform versions (IntelliJ IDEA Community 2025.1.4.1 and RustRover 2025.1.6 plugin verification) are evidenced by repository configuration. | Reverify any supported-host change. | Environment |
| KEL-014 | No runtime, target compiler, multicore, timing, memory, or interference analysis is performed. | Obtain target-specific evidence. | Assurance boundary |
| KEL-015 | Rust markers are read lexically: macros are not expanded, `cfg` predicates are not evaluated, and `#[path]` modules are not followed, so macro-generated items and markers are not traced and inactive `cfg` variants are reported. Markers inside a macro invocation or `cfg_attr`, and on items in `const` initializers, fields, variants, statements, or expressions are reported by the inspection rather than traced. | Keep traced Rust items and markers in literal source; review inspection warnings and `cfg` variants in the export. | Detection |
| KEL-016 | Rust element names derive from the nearest Cargo `[package] name` and file layout; `[lib] name`, `#[path]`, and re-exports are not resolved, and same-named `cfg` variants receive a suffix. | Use names consistently within a baseline; review renames as changed traces. | Data |
| KEL-017 | Only `#[requirements(...)]` is checked by the compiler; the doc-comment form is checked only by the IDE inspection. | Prefer the attribute where a dependency is acceptable; review inspection results. | Detection |
| KEL-018 | The Rust type gutter aggregates coverage and classification only from public, non-test `impl` methods in the same file and module; `impl` blocks in other files or modules are not included, whereas the Java class gutter aggregates every non-private method declared in the class. | Review the type's methods in the QVLx Trace matrix, which lists every traced method. | Presentation |
| KEL-019 | Java local and anonymous classes are named like javac (`Outer$1Local`, `Outer$1`) by counting them in source order per enclosing class; the number can differ from the compiled class file when such a class is declared in a lambda or in another anonymous class's constructor arguments, and adding one renumbers later ones. | Review renames as changed traces in baseline comparison; prefer named member classes for traced code. | Data |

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
