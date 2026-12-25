# Configuration Audit Checklist

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-CAU-001 |
| Revision | [TBD] |
| Status | Template |
| Owner | [TBD] |
| Approver | [TBD] |

## Purpose

Audit physical/functional correspondence of the configured tool, evidence, and
release artifacts.

## Scope and roles

Baseline: [tag/commit/TBD]. CM auditor [TBD], technical reviewer [TBD],
QA/approval [TBD]. Inputs: SCMP, release candidate, manifests/hashes, build and
test evidence. Output: audit disposition and open discrepancy list.

## Checklist

| ID | Audit check | Evidence / status |
|---|---|---|
| CAU-01 | Repository revision and tag/branch identify the candidate; workspace changes inventoried | [TBD] |
| CAU-02 | `pluginVersion` equals descriptor/distribution metadata and release notes | [TBD] |
| CAU-03 | Gradle wrapper, JDK, IntelliJ, Kotlin, Gson, JUnit, and build workflow versions identified | [TBD] |
| CAU-04 | Modified source, tests, schemas, resources, workflows, and docs map to approved changes | [TBD] |
| CAU-05 | Annotation API compatibility package names and persisted settings migration reviewed | [TBD] |
| CAU-06 | JSON schema version and verifier expected report/schema version agree | [TBD] |
| CAU-07 | Test/verification artifacts correspond to exact candidate and command | [TBD] |
| CAU-08 | Plugin ZIP, annotation JAR(s), and intended verifier distribution are complete and hashed | [TBD] |
| CAU-09 | No generated build/IDE state, credential, absolute path, or customer evidence is in release inputs | [TBD] |
| CAU-10 | LICENSE/NOTICE and brand/proprietary asset treatment reviewed | [TBD] |
| CAU-11 | UI export, context, source revision, settings, hash, and verifier output are cross-referenced | [TBD] |
| CAU-12 | CI and release workflow logs identify commit, runner, artifact upload, and failures | [TBD] |
| CAU-13 | Known errors, limitations, deviations, and qualification conditions match release notes | [TBD] |
| CAU-14 | Retention repository, permissions, backup, retrieval, and review controls are documented | [TBD] |
| CAU-15 | Approval record identifies exact hashes and conditions; no overclaim exists | [TBD] |

## Acceptance criteria

No unexplained mismatch, unauthorized change, missing required artifact, or
evidence tied to a different baseline. Every discrepancy has a recorded owner,
impact, corrective action, and disposition.

## Records and limitations

Retain the configuration index/manifests, source tree identity, dependency
inventory, workflow logs, artifacts/hashes, audit evidence, discrepancies,
approvals, and retention record. A checksum provides integrity detection, not an
electronic signature or immutable-record claim.

Audit result: [PASS / PASS WITH ACTIONS / FAIL / TBD].

