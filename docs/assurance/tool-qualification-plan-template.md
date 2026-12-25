# Tool Qualification Plan Template

> **Template.** Qualification need, criteria, authority, and methods are
> project/applicant decisions. Completion is not implied.

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-TQP-001 |
| Revision | [TBD] |
| Status | Template — not completed evidence |
| Owner | [TBD] |
| Approver | [TBD applicant/project authority] |

## Purpose

Plan assessment of the QVLx tool for one specified development-tool use.

## Scope

Project/system: [TBD]. Exact tool service: [TBD: scan, export, or verifier].
Tool version/artifact/hash: [TBD]. Target/lifecycle items affected: [TBD].
Host: [TBD]. Excluded claims: target-runtime correctness, standard compliance,
authority approval, signature, and immutable-record claims.

## Roles, inputs, and outputs

Roles and independence: tool owner [TBD], verifier/assessor [TBD], QA/CM [TBD],
applicant authority [TBD]. Inputs: [SRS](software-requirements-specification.md),
[SDD](software-design-description.md), [ICD](interface-control-document.md),
selected standards, source/build, test and known-error records. Outputs:
qualification evidence index, results, residual risk, report, and approval.

## Qualification determination

- Development tool or verification tool use: [TBD].
- Applicable standard/regulation and revision: [TBD/TBC].
- Could an erroneous output fail to be detected by the normal process? [TBD].
- Classification/criterion and applicant rationale: [TBD].
- Independent checks that detect errors: [TBD].
- Required qualification/service-history path: [TBD].

## Operational requirements

Record the exact approved settings, Java scope, profile/classifications, policy
flags, Jira URL assumptions, report filters, baseline use, verifier invocation,
expected exit codes, artifact retention, and user training. For every output,
state who independently reviews and what non-tool evidence detects an error.

## Verification strategy

| Item | Method and environment | Acceptance | Record |
|---|---|---|---|
| Functional requirements | [TBD] | [TBD] | [TBD] |
| Robust input/error handling | [TBD] | [TBD] | [TBD] |
| Export/schema integrity | [TBD] | [TBD] | [TBD] |
| Baseline/diff integrity | [TBD] | [TBD] | [TBD] |
| Configuration reproducibility | [TBD] | [TBD] | [TBD] |
| Known-error evaluation | [TBD] | [TBD] | [TBD] |

## Applicability

Reference [DO-178C matrix](do178c-compliance-matrix.md) and
[CAST-32A guidance](cast32a-applicability-guidance.md) where the applicant marks
them applicable. Qualification of QVLx does not qualify an unmodified IDE, JDK,
GitHub Actions runner, target compiler, cFS, rustcfs, or hardware.

## Acceptance criteria

Qualification testing is complete when all selected TOR requirements are
reviewed, exact tool/configuration are reproducible, all anomalies are
dispositioned, detection controls are effective for the claimed use, residual
limitations are accepted, and the applicant records approval.

## Limitations and records

[TBD: list blocked/untested claims and service-history limits.] Retain source and
artifact hashes, build/test logs, controlled data, verifier outputs, reviews,
known-error list, deviations, report, and applicant disposition.

