# Software Design Description

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-SDD-001 |
| Revision | 0.1 |
| Status | Evidence-grounded draft; project review required |
| Owner | TBD |
| Approver | TBD |

## Purpose

Describe the current decomposition and data/control flow at a level suitable
for trace review and configuration control.

## Scope and roles

Scope: source-level plugin architecture, annotation API, evidence builder, and
standalone verifier. Design author [TBD], reviewer [TBD], and approver [TBD].
UI presentation details and JetBrains internals are not exhaustively specified.

## Inputs and outputs

`@Requirements` source plus project state enter through Java PSI and settings;
Rust and C/C++ markers enter as source text through the platform file index.
Outputs are `TraceArtifact` analyses, matrix/review UI, CSV/JSON, local
baselines, and verifier results. The schema is the portable output boundary.

## Design decomposition

| Component | Responsibility | Main interfaces |
|---|---|---|
| Annotation API | Declares identifiers, URLs, classification, rationale | Java annotation class |
| Annotation API recognition | Recognizes current/legacy fully qualified names | PSI annotations |
| Settings/profiles | Stores project policy, taxonomy, Jira base URL, baseline context | Project persistent state |
| Scanner | Finds in-scope classes/methods/optional fields and builds source elements | PSI search and `ScanConfig` |
| Source scanner extensions | Language-specific scanners merged by the language-neutral scanner façade | `TraceSourceScanner` extension point |
| Rust scanner and editor support | Lexically parses Rust items and markers; provides gutter, highlighting, and inspection | `RustTraceParser`; `qvlx-rust.xml` |
| C/C++ scanner and editor support | Lexically parses CLion Nova C/C++ items and markers, merges declarations/definitions, and provides gutter, highlighting, inspection, and quick fixes | `CppTraceParser`; `CppRequirementsScanner`; `qvlx-cpp.xml` |
| Rust marker crate | Checks `#[requirements(...)]` arguments at compile time; returns items unchanged | `rust/qvlx-trace` proc-macro attribute |
| Coverage/view logic | Derives advisory states and filter/navigation decisions | UI and `CodeElementInfo` |
| Trace model | Builds matrix, issues, orphans, links, and conflicts | `TraceArtifact` / `TraceAnalysis` |
| Report builder | Produces deterministic CSV and JSON | `TraceReportContext` and schema |
| Scan lifecycle | Coalesces generations and rejects stale results | request/start/accept/finish state |
| Baseline | Fingerprints, encodes, signs, verifies, and compares | `TraceBaselineEntry` and local key |
| Verifier | Strictly reads, validates, diffs, and renders JSON evidence | Path or model, exit code |
| IntelliJ extension wiring | Registers settings and tool window in the core descriptor; Java, Rust, and C/C++ editor and scanner features in optional descriptors | `plugin.xml`; `qvlx-java.xml`; `qvlx-rust.xml`; `qvlx-cpp.xml` |

## Data and control flow

1. A scan request is generation-numbered and waits for IntelliJ smart mode.
2. A read action runs each registered source scanner (Java PSI, Rust/C/C++ source) with the selected scope.
3. Scan entries are converted to stable trace artifacts.
4. Policy analysis creates matrix rows, issues, and review priorities.
5. UI filtering selects displayed artifacts while retaining project-wide reverse
   counts in export.
6. Export is blocked when analysis is stale or incomplete.
7. JSON records include report counts, artifacts, complete matrix, and removals.
8. The verifier parses strictly, checks self-consistency, treats issues as policy
   gaps, and optionally diffs a baseline report.

## Design constraints

- Java, Rust, and C/C++ on IntelliJ-platform IDEs only; UI is not a target-runtime service.
- Rust support depends only on platform APIs and source text, not on Rust
  plugin PSI, so markers are read without macro expansion or `cfg` evaluation.
- CLion Nova exposes no C/C++ frontend symbol PSI. C/C++ support therefore
  parses project source lexically, does not expand macros or evaluate
  preprocessor conditions, and must not import CLion language classes.
- URL resolution accepts configured/explicit HTTPS Jira paths only.
- Full-project matrix can reference artifacts omitted from a filtered JSON
  artifact list by design.
- Baseline authentication is local to the creating IDE and does not establish
  a portable signature.
- A `FULL` traceability state denotes identifier/link presence under the
  current coverage calculation, not requirement satisfaction.

## CLion Nova platform spike

The CLion 2025.3.1 distribution inspected during plugin verification registers:

- frontend language ID `C++`;
- file types `C/C++` and `C/C++ Header`;
- C/C++ source and header extensions listed in `CppTraceFiles.SOURCE_EXTENSIONS`;
- optional host module alias `com.intellij.modules.clion`; and
- the Nova C/C++ language provider `org.jetbrains.plugins.clion.radler`.

`qvlx-cpp.xml` registers inspection and annotator features by the `C++`
language string and does not import Nova classes. Gutter integration uses an
annotation range rather than a token-level line-marker leaf, so no C/C++ PSI
symbol leaf is required. `verifyPlugin` confirms the dependency graph loads
against CLion `CL-253.29346.141`; release-specific UI smoke evidence for gutter
interaction, `FilenameIndex` contents, and `TestSourcesFilter` behavior remains
required before a release is accepted.

## Safety/security controls

CSV cells neutralize spreadsheet formula prefixes. JSON reader rejects extra
input and inconsistent structures. Baseline key use and HMAC comparison are
local. Project settings must not contain credentials. All external requirements
and exported evidence are untrusted review inputs until validated.

## Applicability and acceptance criteria

The design is acceptable when SRS IDs map to components and tests, interfaces
match the ICD, the selected host/version is documented, and no implemented
feature is silently relied upon beyond the stated tool boundary.

## Limitations and records

This SDD does not specify JetBrains internal guarantees, target runtime
behavior, availability, performance bounds, or multicore behavior. Records:
design review minutes, source revision, interface/schema revision, design-test
trace, and approved deviations.

