# Quality Assurance / Software Quality Assurance Plan

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-QAIP-001 |
| Revision | 0.1 |
| Status | Template/baseline plan |
| Owner | TBD |
| Approver | TBD |

## Purpose

Define independent process checks for development, verification, evidence, and
release of the QVLx development tool.

## Scope and roles

Applies to source, tests, schemas, CI/workflows, controlled documents, and
release artifacts. QA owner [TBD], developers/verifiers [TBD], configuration
manager [TBD], and approval authority [TBD]. QA independence level is [TBC].

## Inputs and outputs

Inputs: lifecycle plans, change records, code reviews, test/build logs, schema,
known errors, and release candidate. Outputs: reviews, audit records, metrics,
nonconformance/deviation dispositions, and release recommendation.

## Quality controls

| Control point | Check | Record |
|---|---|---|
| Change entry | Requirement, claim, risk, compatibility, owner defined | Change form |
| Design/code review | SRS/SDD/ICD consistency, untrusted inputs, threading, secrets | Review record |
| Test review | Atomic requirement coverage, negative cases, environment | Test report |
| Evidence review | Input path/hash, schema, counts, links, policy gaps | Verifier/export review |
| Documentation review | No compliance/certification/signature/immutability overclaim | Approval record |
| Configuration | Revision, artifact content and hashes, dependency record | SCMP/audit checklist |
| Release | CI result, plugin compatibility, artifact checks, notes | Release evidence checklist |
| Problem | Known error reproduced, risk/impact and workaround | Error/deviation record |

## Acceptance criteria

Evidence is acceptable if attributable, reviewable, retrievable, versioned,
consistent with the released item, and approved under the project's controls.
Open issues must have owner, impact, workaround, target disposition, and
authority as required.

## Applicability and limitations

This plan controls a development-tool project, not target runtime assurance or
applicant certification. A Git/GitHub record is controlled only to the extent
the project defines access, retention, identity, and review policy; this package
does not claim immutable records or electronic signatures.

## Records

Retain review checklists, pull request/CI references, audit and nonconformance
logs, approved deviations, metrics, configuration index, release package, and
archive/retention evidence.

