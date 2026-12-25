# Release Evidence Checklist

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-REL-001 |
| Revision | [TBD] |
| Status | Template |
| Owner | [TBD] |
| Approver | [TBD] |

## Purpose

Confirm that a defined repository baseline and its evidence are release-ready.

## Scope, roles, inputs, and outputs

Release candidate: [tag/commit/TBD]. Version: [TBD]. QA/CM [TBD], build owner
[TBD], verifier [TBD], release authority [TBD]. Inputs are audited source,
plans/results, workflow outputs, and candidate artifacts. Output is a release
decision with retained evidence.

## Checklist

| ID | Check | Evidence / result |
|---|---|---|
| REL-01 | Change records, SRS/design/interface impacts, and deviations reviewed | [TBD] |
| REL-02 | `pluginVersion`, changelog, plugin descriptor, and release notes agree | [TBD] |
| REL-03 | Exact JDK, Gradle, IntelliJ, Kotlin/Gson/dependency and runner identities recorded | [TBD] |
| REL-04 | Required clean test/verifier test/plugin verification/build commands completed | [TBD] |
| REL-05 | Annotation and verifier artifacts built and inventoried | [TBD] |
| REL-06 | Plugin ZIP content includes code, descriptor, icons, LICENSE/NOTICE; no secrets/customer data | [TBD] |
| REL-07 | JSON schema/export version and CLI consumer compatibility reviewed | [TBD] |
| REL-08 | Requirement-test matrix and test report accepted; failures/gaps dispositioned | [TBD] |
| REL-09 | Known errors reviewed for release version and use | [TBD] |
| REL-10 | Artifact SHA-256 hashes recorded; download/retrieval path controlled | [TBD] |
| REL-11 | GitHub release is draft/prerelease/publication state correct and access reviewed | [TBD] |
| REL-12 | No claim of certification, authority approval, signature, immutability, or target-runtime assurance | [TBD] |
| REL-13 | Configuration and evidence audit complete | [TBD] |
| REL-14 | Retention and rollback/withdrawal process identified | [TBD] |
| REL-15 | Release authority approval and conditions recorded | [TBD] |

## Acceptance criteria

Release only when all required items are PASS or have an approved deviation,
candidate hashes match retained artifacts, and the released version is the
tested/audited version. Publication state and intended consumers are documented.

## Limitations and records

The workflow's "verified release" label refers to build/plugin checks, not
authority acceptance. Retain completed checklist, CI/release run, tag, source
revision, artifacts, hashes, audit, test/trace records, reviews, approvals, and
deviations.

Release decision: [APPROVE / CONDITIONAL / REJECT / TBD]. Rationale: [TBD].

