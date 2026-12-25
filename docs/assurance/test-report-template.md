# Software Test Report Template

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-STR-001 |
| Revision | [TBD] |
| Status | Template — not an execution result |
| Owner | [TBD] |
| Approver | [TBD] |

## Purpose

Record actual verification execution, environment, results, and trace status for
one controlled baseline.

## Scope and roles

Baseline/revision: [TBD]. Tool/artifact/hash: [TBD]. Environment: [OS/JDK/IDE/
Gradle/runner TBD]. Test executor [TBD], reviewer [TBD], QA/applicant [TBD].
Inputs: approved SVP/STP, SRS, SDD/ICD, source/configuration and test procedures.
Output: this completed report and linked raw evidence.

## Test summary

| Suite/command | Start/end | Pass/fail | Raw result | Notes/deviation |
|---|---|---|---|---|
| `:trace-evidence-verifier:test` | [TBD] | [TBD] | [TBD] | [TBD] |
| root `test` | [TBD] | [TBD] | [TBD] | [TBD] |
| `verifyPlugin` | [TBD] | [TBD] | [TBD] | [TBD] |
| `:annotations:build` | [TBD] | [TBD] | [TBD] | [TBD] |
| `buildPlugin` | [TBD] | [TBD] | [TBD] | [TBD] |
| `verifyTraceEvidence` | [TBD] | exit [TBD] | [TBD] | [TBD] |

## Requirement coverage

Populate from the [trace matrix](requirement-test-trace-matrix.csv):

| Requirement | Test/procedure | Expected | Actual | Status | Defect/deviation |
|---|---|---|---|---|---|
| [TBD] | [TBD] | [TBD] | [TBD] | [TBD] | [TBD] |

## Findings

- New/changed failures: [TBD].
- Skipped/not-run tests and rationale: [TBD].
- Known errors encountered: [TBD].
- Environment/configuration deviations: [TBD].
- Test coverage limits: [TBD].

## Acceptance criteria

All required tests/procedures are executed against the identified baseline;
negative cases observe expected outcomes; unexplained failures are absent;
requirement trace is complete; raw evidence is retained; and open limitations
have approved dispositions.

## Limitations and records

A PASS does not qualify the tool, prove target correctness, or establish
standards compliance. Records: command transcript, CI run, XML/HTML reports,
plugin-verifier output, exported/verified JSON, source/artifact hashes, review,
changes/deviations, and completed matrix.

Overall disposition: [PASS / FAIL / CONDITIONAL / TBD]. Approval: [TBD].

