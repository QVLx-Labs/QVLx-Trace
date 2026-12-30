# CI / DevSafeOps Pipeline Guide

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-CI-001 |
| Revision | 0.1 |
| Status | Evidence-grounded guide; project tailoring required |
| Owner | TBD |
| Approver | TBD |

## Purpose

Describe a controlled source-to-release flow and tie QVLx UI exports and the
standalone verifier to that flow without claiming the repository workflow
already implements every assurance gate.

## Scope and roles

Scope: tool repository CI, release workflow, and consuming-project trace
evidence. Build/CI owner [TBD], developer [TBD], verifier/evidence reviewer
[TBD], QA/CM [TBD], release authority [TBD]. Target runtime execution is outside
scope.

## Inputs and outputs

Inputs: reviewed source revision, Gradle wrapper/dependencies, Java 21, JDK/IDE
version, target project Java source/annotations/settings, and approved report
scope. Outputs: tests, plugin verification, distributions, JSON evidence,
verifier summary, coverage records if produced, audit/release package, and
retained hashes.

## Pipeline model

```text
controlled source
  -> build and dependency resolution
  -> automated test
  -> plugin compatibility verification
  -> package / annotation / verifier artifacts
  -> project trace export (UI)
  -> verifier and review
  -> evidence/configuration audit
  -> retention
  -> approved release
```

### 1. Source

Record commit/tag, approved change, environment, `pluginVersion`, and
`requirements-traceability.xml` settings for the consuming project. Never
commit secrets or customer data.

### 2. Test

Current [CI](../../.github/workflows/ci.yml) runs:

```powershell
.\gradlew.bat clean :trace-evidence-verifier:test test verifyPlugin :annotations:build buildPlugin
```

Project workflows must preserve raw reports, command status, runner identity,
and selected revision.

### 3. Coverage

The current repository does not include a coverage task in CI. If the project
requires line/branch/MC/DC or other target coverage, use an approved separate
process and record tool/version. QVLx's "coverage" display is annotation/link
presence, not executable statement or test coverage.

### 4. Artifact

CI uploads the plugin ZIP, annotation JAR, and verifier distribution. Release currently creates a draft and can publish it as a stable release or
prerelease based on the workflow input.
Inventory exact names, include the verifier if required, and calculate hashes.

### 5. UI evidence and verification

In the reviewed consuming-project IDE:

1. Wait for “Updated”; confirm scan scope and framework/policies.
2. Review filters and attention items; correct or disposition all unsupported
   placeholders.
3. Export versioned JSON (and CSV as review convenience).
4. Record settings, source revision, generated file hash, and export time/scope.
5. Run:

```powershell
.\gradlew.bat verifyTraceEvidence '-PtraceEvidence=path\current.json' `
  '-PtraceBaselineEvidence=path\previous.json'
```

The optional baseline is a prior exported JSON report, not necessarily the
IDE-local HMAC baseline. Exit 0 means valid/no policy gaps; 1 means valid/policy
gaps; 2 means usage/format/structure failure. The project, not the verifier,
decides which result is releasable and which independent review detects an
incorrect trace.

### 6. Verification review

An approved reviewer must check report identity/context, schema, counts,
matrix/links, policy gaps, diffs, known errors, and external requirement truth.
Attach verifier stdout and exit code; `PASS` is not certification.

### 7. Retention

Store source/config revision, workflow, logs, JUnit/XML reports, plugin-verifier
output, artifact hashes, UI exports, verifier output, coverage records, reviews,
deviations, and release/audit records in the controlled destination [TBD].
Retention, backup, permissions, and immutability claims require project policy.

### 8. Release

Use [release](release-evidence-checklist.md) and
[configuration audit](configuration-audit-checklist.md) checklists. The workflow release is manually dispatched, records whether the candidate is
a prerelease, and creates a draft; publication requires the release authority's
review and approval.

## Applicability and acceptance criteria

Each pipeline use is accepted when all gates expected by the project are
versioned, evidence hashes match the released item, non-zero results are
dispositioned, and the project records the verifier/UI limitations and
independent checks.

## Limitations and records

This guide does not claim the existing GitHub workflows enforce signature,
immutability, secrets-scanning, code-scanning, coverage, or retention. Records
are the change, CI/release run IDs, raw logs, artifacts, exports, verifier
output, coverage, audit, approval, and retention evidence.

