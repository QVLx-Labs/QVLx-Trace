# Software Requirements Specification / Tool Operational Requirements

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-SRS-001 |
| Revision | 0.1 |
| Status | Evidence-grounded draft; project review required |
| Owner | TBD |
| Approver | TBD |

## Purpose

Define uniquely identified, atomic requirements for the currently evidenced
QVLx development-tool behavior. Each statement is a testable capability
statement, not a guarantee of target correctness or standards compliance.

## Scope, roles, inputs, and outputs

The scope is the Java/Rust/C/C++ IntelliJ-platform plugin (IntelliJ IDEA,
RustRover, and CLion Nova), the Rust marker crate, and the standalone evidence
verifier. Inputs are Java PSI data, Rust/C/C++ source text, annotations and
markers, settings, and JSON evidence; outputs are
UI state, exports, baselines, verifier findings, and exit codes. Tool owner,
developer, verifier, and applicant/project authority roles are [TBD].

## Requirements

| ID | Atomic requirement | Repository grounding | Jira |
|---|---|---|---|
| QVLX-SRS-001 | The scanner shall analyze Java classes and methods in the active IntelliJ project scope, including methods of local and anonymous classes under javac binary class names. | `RequirementsScanner.scanProject` | [KAN-9](https://qvlx.atlassian.net/browse/KAN-9) |
| QVLX-SRS-002 | The scanner shall include fields, private methods/fields, and test classes only when the corresponding scan-scope options are selected. | `RequirementsScanner.ScanConfig` and UI scope controls | [KAN-8](https://qvlx.atlassian.net/browse/KAN-8) |
| QVLX-SRS-003 | The scanner shall omit generated classes and synthetic method patterns from normal results. | `RequirementsScanner.isGeneratedClass/isSyntheticMethod` | [KAN-10](https://qvlx.atlassian.net/browse/KAN-10) |
| QVLX-SRS-004 | The plugin shall recognize the current and two retained legacy annotation package names. | `RequirementsAnnotationApi` | [KAN-7](https://qvlx.atlassian.net/browse/KAN-7) |
| QVLX-SRS-005 | The tool shall extract requirement IDs, explicit Jira URLs, classification, and implementation rationale from a supported annotation. | `RequirementsScanner.scanElement` | [KAN-11](https://qvlx.atlassian.net/browse/KAN-11) |
| QVLX-SRS-006 | The tool shall resolve only recognized HTTPS Jira browse links, with no URL user-info, query, or fragment. | `RequirementsLinks` | [KAN-12](https://qvlx.atlassian.net/browse/KAN-12) |
| QVLX-SRS-007 | The project shall be able to select a framework profile and, where project-defined, supply isolated custom classification labels. | `RequirementsComplianceSettings`; `ComplianceFrameworks` | [KAN-6](https://qvlx.atlassian.net/browse/KAN-6) |
| QVLX-SRS-008 | The tool shall canonicalize recognized aliases within the selected profile, ignoring case and separators, and shall not translate a value across profiles. | `ComplianceFrameworks.Profile` | [KAN-13](https://qvlx.atlassian.net/browse/KAN-13) |
| QVLX-SRS-009 | The project shall be able to require classification, external link, and rationale evidence independently. | `RequirementsComplianceSettings.State` | [KAN-5](https://qvlx.atlassian.net/browse/KAN-5) |
| QVLX-SRS-010 | The inspection shall report absent identifiers, invalid links/classifications, conflicting classification attributes, and policy-required missing fields. | `RequirementsAnnotationInspection` | [KAN-14](https://qvlx.atlassian.net/browse/KAN-14) |
| QVLX-SRS-011 | Inspection quick fixes shall preserve source structure and shall use reviewable placeholders when evidence is not known. | `RequirementsAnnotationQuickFixLogic`, `RustMarkerFixer`, `CppMarkerFixer` | [KAN-15](https://qvlx.atlassian.net/browse/KAN-15) |
| QVLX-SRS-012 | The analysis shall group each requirement identifier with its implementing artifacts and their applicable links/classifications. | `TraceabilityAnalysis.evaluateArtifacts` | [KAN-19](https://qvlx.atlassian.net/browse/KAN-19) |
| QVLX-SRS-013 | The review queue shall report each applicable evidence-gap kind for an artifact once, ordered by defined priority. | `TraceabilityModel.TraceIssueKind` | [KAN-16](https://qvlx.atlassian.net/browse/KAN-16) |
| QVLX-SRS-014 | The UI shall provide code and external-link navigation for current filtered results. | `RequirementsToolWindowContent` | [KAN-24](https://qvlx.atlassian.net/browse/KAN-24) |
| QVLX-SRS-015 | CSV export shall contain the filtered artifacts, report context, full-project reverse-trace data, baseline states, and formula-safe text. | `TraceReportBuilder.buildCsv`; `RequirementsReportCsv` | [KAN-17](https://qvlx.atlassian.net/browse/KAN-17) |
| QVLX-SRS-016 | JSON export shall follow schema version 1 and deterministically represent report summary, artifacts, complete matrix, and explicit removals. | `TraceReportBuilder.buildJson`; evidence JSON schema | [KAN-21](https://qvlx.atlassian.net/browse/KAN-21) |
| QVLX-SRS-017 | A trace fingerprint shall include stable identity and trace metadata and use SHA-256; baseline comparison shall identify NEW, CHANGED, CURRENT, and REMOVED states. | `TraceBaseline` | [KAN-20](https://qvlx.atlassian.net/browse/KAN-20) |
| QVLX-SRS-018 | A stored baseline shall be authenticated with an IDE-local HMAC key and shall be excluded from comparison when untrusted or context-mismatched. | `RequirementsComplianceSettings`; `BaselineTrustStore` | [KAN-22](https://qvlx.atlassian.net/browse/KAN-22) |
| QVLX-SRS-019 | Source/module changes shall mark analysis stale, and obsolete scan results shall not replace a newer scan generation. | `RequirementsScanLifecycle`; tool-window listeners | [KAN-18](https://qvlx.atlassian.net/browse/KAN-18) |
| QVLX-SRS-020 | Export and baseline capture shall be unavailable while analysis is not current or complete. | `RequirementsViewLogic.mayUseAnalysis` | [KAN-23](https://qvlx.atlassian.net/browse/KAN-23) |
| QVLX-SRS-021 | The verifier shall reject unsupported JSON type/version, malformed/trailing JSON, invalid value types, and inconsistent summary/matrix references. | `TraceEvidenceJsonReader`; `TraceEvidenceConsistency` | [KAN-29](https://qvlx.atlassian.net/browse/KAN-29) |
| QVLX-SRS-022 | The verifier shall optionally compare current and baseline reports for new, changed, removed artifacts and new issue references. | `TraceEvidenceVerifier.compare` | [KAN-25](https://qvlx.atlassian.net/browse/KAN-25) |
| QVLX-SRS-023 | The verifier CLI shall return 0 for valid/no gaps, 1 for valid/policy gaps, and 2 for usage/format/structure failure. | `TraceEvidenceVerifyCli` | [KAN-27](https://qvlx.atlassian.net/browse/KAN-27) |
| QVLX-SRS-024 | The tool shall use local project PSI/settings for trace analysis and shall not automatically query Jira or other requirement systems. | `README` privacy model; `RequirementsLinks` | [KAN-30](https://qvlx.atlassian.net/browse/KAN-30) |
| QVLX-SRS-025 | Every user-facing compliance/readiness indication shall be advisory and shall not certify target product compliance or tool qualification. | `README` compliance model; tool limitations | [KAN-28](https://qvlx.atlassian.net/browse/KAN-28) |
| QVLX-SRS-026 | The tool shall not infer classification criticality from source or target behavior. | `README` compliance model; profile data | [KAN-26](https://qvlx.atlassian.net/browse/KAN-26) |
| QVLX-SRS-027 | The plugin shall register Java, Rust, and C/C++ scanning and editor features only when the host IDE provides the applicable optional language support. | `plugin.xml` optional dependencies; `TraceSourceScanner` | [TBD] |
| QVLX-SRS-028 | The tool shall extract requirement IDs, explicit Jira URLs, classification, and implementation rationale from Rust attribute and doc-comment markers on functions, methods, structs, enums, unions, traits, constants, and statics, including items declared inside function bodies. | `RustTraceParser`; `RustRequirementsScanner` | [TBD] |
| QVLX-SRS-029 | The Rust scanner shall apply the private, test, and field scan-scope options to Rust visibility, test context, and constant/static items. | `RustRequirementsScanner.includes` | [TBD] |
| QVLX-SRS-030 | The Rust inspection shall report malformed markers, every marker that is not attached to a traced item, and the evidence-policy findings reported for Java annotations. | `RustRequirementsMarkerInspection`; `RustMarkerRules` | [TBD] |
| QVLX-SRS-031 | The `qvlx-trace` attribute shall reject malformed marker arguments at compile time and shall otherwise return the marked item unchanged. | `rust/qvlx-trace/src/lib.rs` | [TBD] |
| QVLX-SRS-032 | Under the ISO 26262 profile, the tool shall accept the ASIL decomposition notation `ASIL X(Y)` or `QM(Y)` only where X does not exceed Y, shall rank it as X, and shall preserve the notation in reports. | `ComplianceFrameworks.Profile.classify` | [TBD] |
| QVLX-SRS-033 | When a classification is invalid in the active profile, the inspection shall name the other standard-defined profiles in which the value is a distinctive label, and shall still report the value as invalid. | `ComplianceFrameworks.frameworksDefining`; `RequirementsAnnotationQuickFixLogic` | [TBD] |
| QVLX-SRS-034 | C/C++ scanning and editor features shall register only when the host provides CLion Nova support. | `plugin.xml`; `qvlx-cpp.xml` | [TBD] |
| QVLX-SRS-035 | The C/C++ scanner shall extract supported Doxygen-comment markers on functions, member functions, classes, structs, unions, enums, and namespace/static variables using a lexical, dependency-free source parse. | `CppTraceParser`; `CppRequirementsScanner` | [TBD] |
| QVLX-SRS-036 | The C/C++ scanner shall apply private, test, and field scope controls using lexical visibility, test paths/names, IDE test roots, and item kind. | `CppRequirementsScanner.includes`; `CppTraceNaming` | [TBD] |
| QVLX-SRS-037 | The C/C++ inspection shall report malformed markers, unsupported marker targets, duplicate markers, and evidence-policy findings. | `CppRequirementsMarkerInspection`; `CppMarkerRules` | [TBD] |
| QVLX-SRS-038 | The C/C++ scanner shall merge a declaration and matching definition into one trace artifact, use the marked occurrence for navigation, and warn when both occurrences carry markers. | `CppRequirementsScanner`; `CppTraceParser` | [TBD] |

## Applicability

Requirements apply to the documented repository revision only. IDE UI behavior,
platform compatibility, unsupported language behavior, and project-specific
classifications require direct review. Any change to exports, scanning scope,
settings, CLI contract, or claims requires impact analysis.

## Acceptance criteria

Each applicable requirement receives a test, inspection, or controlled review
record in the [requirement-test trace matrix](requirement-test-trace-matrix.csv).
No open HIGH/critical limitation is acceptable for the claimed use without an
approved deviation.

## Limitations and records

These requirements do not add target-runtime requirements or replace applicant
planning. Records: source revision, approved SRS revision, requirement reviews,
test results, verifier outputs, open deviations, and change history.

## Tool operational requirements (TOR)

Before use, the project shall define: approved version; JDK/IDE; Java/Rust/C/C++
source scope; framework; custom labels; policies; Jira URL rules; baseline trust-store
ownership; evidence destinations; verifier command; expected exit codes; report
review responsibility; artifact retention; and change-control authority. These
are project decisions, currently [TBD].
