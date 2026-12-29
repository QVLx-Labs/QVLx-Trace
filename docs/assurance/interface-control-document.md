# Interface Control Document

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-ICD-001 |
| Revision | 0.1 |
| Status | Evidence-grounded draft |
| Owner | TBD |
| Approver | TBD |

## Purpose

Control the human, file, UI, build, and CLI interfaces relied upon by the QVLx
development tool.

## Scope and roles

Interface owners: product/development [TBD], CI owner [TBD], evidence consumer
[TBD], and applicant/project authority [TBD]. This ICD does not define a
target-runtime execution interface.

## Interface summary

| ID | Producer | Consumer | Data/control | Contract and constraints |
|---|---|---|---|---|
| QVLX-ICD-001 | Java author | Plugin | `com.qvlx.requirements.Requirements` | TYPE, METHOD, FIELD, CONSTRUCTOR; retained runtime annotation |
| QVLX-ICD-002 | Project owner | Plugin settings | Framework ID, custom labels, Jira base URL, policies | Stored in project `requirements-traceability.xml`; no credentials |
| QVLX-ICD-003 | IntelliJ PSI | Scanner | Classes/methods/optional fields and source locations | Java modules; smart/read action; scope filters |
| QVLX-ICD-004 | Plugin | User | Tool window, inspections, gutter markers, navigation | Point-in-time, advisory, current-scan gating |
| QVLX-ICD-005 | Plugin | Reviewer/CI | CSV report | Deterministic ordering, UTF-8, CRLF rows, formula-safe cells |
| QVLX-ICD-006 | Plugin | Verifier/consumer | JSON evidence schema v1 | Exact fields; no unknown properties; complete matrix |
| QVLX-ICD-007 | Plugin | IDE-local state | Encoded baseline, capture time/context, HMAC | Trust is valid only in creating IDE trust store |
| QVLX-ICD-008 | Build/CI | Verifier CLI | Current JSON path and optional baseline JSON path | Gradle `verifyTraceEvidence` or packaged CLI |
| QVLX-ICD-009 | Verifier | CI/user | Text summary and process exit code | 0 valid/no gaps; 1 valid/gaps; 2 malformed/usage failure |
| QVLX-ICD-010 | Rust author | Plugin; Rust compiler | `#[requirements(...)]`, `#[qvlx_trace::requirements(...)]`, or a doc-comment line starting `@requirements(...)` | Keys `value`, `jira_urls`, `description`, `classification`; positional IDs first; string literals only; attribute errors fail compilation |
| QVLX-ICD-011 | Rust source files | Rust scanner | Project `.rs` text and nearest `Cargo.toml` `[package] name` | Lexical parse, no macro expansion or `cfg` evaluation; loaded only with the Rust plugin; stable IDs `<Kind>:<Rust path>` |
| QVLX-ICD-012 | C/C++ author | C/C++ scanner and inspection | Doxygen comment line starting `@requirements(...)` | Keys `value`, `jira_urls`, `description`, `classification`; positional IDs first; string literals; lists use `[...]`; no compile-time validation |
| QVLX-ICD-013 | C/C++ source files | C/C++ scanner | Project C/C++ text in supported source/header extensions | Lexical parse, no macro expansion, semantic resolution, or preprocessor evaluation; loaded only with CLion Nova; stable IDs `<Kind>:<qualified name>` |

## JSON portability contract

Version 1 is defined at
[`../../src/main/resources/schemas/requirements-traceability-evidence-v1.json`](../../src/main/resources/schemas/requirements-traceability-evidence-v1.json).
Required top-level objects are summary, artifacts, requirement matrix, and
removed artifacts. Consumers must reject an unsupported version and must not
infer missing semantics. Filtered artifacts may coexist with a full reverse
trace matrix; verifier consistency rules explicitly permit that relationship.

## CLI contract

```text
verify-trace-evidence <current-report.json> [<baseline-report.json>]
```

The Gradle interface is:

```powershell
.\gradlew.bat verifyTraceEvidence '-PtraceEvidence=path\current.json' `
  '-PtraceBaselineEvidence=path\baseline.json'
```

Usage, parse, type, schema, or structural failure returns 2. Policy gaps return
1 even when the report is structurally valid. This must be mapped to the chosen
CI gate by the project; the repository CI workflow does not currently call the
verifier task.

## Applicability and acceptance criteria

An interface is accepted when producer/consumer, version, encoding, validation,
failure behavior, and retention are documented and verified at the selected
revision. Breaking changes require migration and schema/contract review.

## Limitations

No automatic Jira API, requirement-management synchronization, electronic
signature, immutable storage, cFS service, Rust/C++ language PSI, or
target-runtime interface exists. A browser-navigation URL is not a downloaded requirement or
evidence of its approval.

## Records

Retain schema/hash, sample reports, CLI stdout/exit status, source/configuration
revision, interface review, compatibility assessment, and deviations.
