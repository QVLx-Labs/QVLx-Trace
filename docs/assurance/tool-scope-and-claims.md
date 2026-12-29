# Tool Scope and Claims

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-TSC-001 |
| Revision | 0.1 |
| Status | Controlled draft |
| Owner | TBD |
| Approver | TBD |

## Purpose

Define what the QVLx plugin and verifier do, the intended claims, and claim
boundaries before a project selects or qualifies them.

## Scope and tool boundary

The assessed development-tool functions are:

- Java annotation discovery and Java PSI scanning;
- Rust `#[requirements(...)]` and doc-comment marker discovery by lexical
  scanning of project Rust source, and compile-time argument checking by the
  `qvlx-trace` attribute crate;
- C/C++ `@requirements(...)` documentation-marker discovery by lexical scanning
  of project source in CLion Nova;
- project-configured framework vocabulary and evidence policies;
- inspections, source navigation, filters, coverage indicators, and matrix/review UI;
- deterministic CSV and versioned JSON exports;
- IDE-local trace fingerprint baselines; and
- standalone JSON consistency/diff verification.

The tool runs in an IntelliJ IDEA, RustRover, or CLion development environment. The
`qvlx-trace` attribute runs only in the Rust compiler and returns the marked
item unchanged. Neither is embedded in or executed by the target product.

## Roles, inputs, and outputs

| Item | Definition |
|---|---|
| Developer/analyst | Supplies Java, Rust, or C/C++ source, annotations or markers, and approved project settings |
| Reviewer | Reviews UI findings, exports, diffs, and unresolved gaps |
| Tool/evaluation owner | Fixes tool configuration and records the tool version |
| Inputs | Java PSI source, `@Requirements`, Rust/C/C++ source text, Cargo/Rust markers, C/C++ markers, project settings, optional baseline JSON |
| Outputs | UI review state, CSV/JSON report, baseline state, verifier summary/exit code |

## Supported claims

Subject to verification for the selected version:

1. The tool can discover supported `@Requirements` annotations on Java classes,
   methods, fields, and constructors, and Rust markers on functions, methods,
   structs, enums, unions, traits, constants, and statics written in source,
   plus supported C/C++ markers on functions, methods, types, and variables.
2. The tool can report requirement identifiers and resolved HTTPS Jira links.
3. The tool can build a deterministic requirement-to-implementation matrix and
   a prioritized set of configured evidence gaps.
4. CSV output applies formula-safe escaping; JSON follows evidence schema
   version 1.
5. A local baseline can detect stable-ID additions, changes, and removals using
   SHA-256 fingerprints; an HMAC checks that baseline in the creating IDE trust
   store.
6. The verifier can reject malformed/inconsistent reports and optionally compare
   current and baseline reports.

These are implementation capabilities, not claims of complete requirements
coverage, correct target behavior, standards compliance, or tool qualification.

## Excluded claims

The tool does **not** claim to:

- determine target software level, ASIL, SIL, hazard severity, or airworthiness;
- translate classifications between standards;
- derive or execute target requirements, tests, coverage, timing, or robustness;
- prove that a requirement implementation is correct;
- contact Jira or a requirements repository automatically;
- certify DO-178C, CAST-32A, or any other standard outcome;
- obtain authority/applicant approval;
- create electronic signatures or immutable records;
- analyze Kotlin, unsupported C/C++ constructs, binary code, target memory, or
  multicore behavior;
- expand Rust macros, evaluate Rust `cfg` predicates, or resolve Rust names
  semantically, or expand C/C++ macros, evaluate preprocessor branches, resolve
  C/C++ overloads/types semantically, or follow includes; or
- check Rust doc-comment markers at compile time.

## Applicability and acceptance criteria

Use is acceptable for a project only when the applicant confirms tool function,
version, host environment, settings, evidence format, limitations, and
independence. Acceptance records must identify actual observed results, not
merely this template. Any unsupported use requires a deviation or a different
tool.

## Limitations and records

Reports are point-in-time review artifacts. A verifier `PASS` means valid
evidence with no reported policy gaps, not correctness or compliance. Retain
the applicable plugin ZIP, verifier distribution, checksums, source revision,
configuration, exported evidence, verifier output, review, and disposition in
the project's controlled repository.

Evidence: [`../../README.md`](../../README.md),
[`../../src/main/kotlin/com/qvlx/requirements/RequirementsScanner.kt`](../../src/main/kotlin/com/qvlx/requirements/RequirementsScanner.kt),
and [`../../trace-evidence-verifier/src/main/kotlin/com/qvlx/traceevidence/TraceEvidenceVerifier.kt`](../../trace-evidence-verifier/src/main/kotlin/com/qvlx/traceevidence/TraceEvidenceVerifier.kt).

