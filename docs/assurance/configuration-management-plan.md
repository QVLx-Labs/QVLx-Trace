# Software Configuration Management Plan

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-SCMP-001 |
| Revision | 0.1 |
| Status | Template/baseline plan |
| Owner | TBD |
| Approver | TBD |

## Purpose

Identify, control, preserve, and audit QVLx development-tool configuration and
the evidence derived from it.

## Scope and roles

Scope: source, annotations module, verifier module, Gradle/wrapper, dependencies,
plugin descriptor/icons, schemas, workflows, controlled documents, test
results, and distributions. Configuration manager [TBD], build owner [TBD],
reviewer [TBD], applicant [TBD].

## Inputs and outputs

Inputs: approved change, baseline source revision, dependency lock/versions,
settings, and build workflow. Outputs: tagged baseline, build products,
checksums, software version description, configuration index, and audit record.

## Configuration identification

Each baseline identifies: repository/commit or tag; `pluginVersion`; JDK and
IntelliJ version; Gradle wrapper; dependency versions; schema version; plugin
ID; annotation artifact; verifier distribution; workflow revisions; operating
system/runner image; generated artifact names; SHA-256 hashes; known errors; and
approved deviations.

## Change control

1. Open a change/deviation record with requirement and impact.
2. Implement on a reviewable branch.
3. Require tests/reviews proportional to the export, UI, scan, settings, or
   persistence impact.
4. Record compatibility/migration effect for annotation namespaces and
   persisted `requirements-traceability.xml`.
5. Approve release baseline, record tag/commit and hashes, and prevent post-build
   substitution through controlled access [TBC].

## Baselines, status accounting, and retention

- Development baseline: reviewed source and test set.
- Verification baseline: source/configuration used to produce test and verifier
  evidence.
- Release baseline: exact source tag, inputs, workflows, distributions, and
  checksums.
- Evidence baseline: reports and verification outputs tied to input hashes.

Project policy must define branch protections, identity controls, storage,
backup, retention, retrieval, and disposition. This package makes no immutability
or electronic-signature claim.

## Audit and acceptance criteria

Use the [configuration audit checklist](configuration-audit-checklist.md).
Acceptance requires exact identifier correspondence, complete configuration
inventory, reproducible build evidence, no unresolved unauthorized changes, and
reviewed limitations/deviations.

## Records

Configuration index, change/deviation records, review approvals, baseline
manifest, dependency/build information, artifact hashes, CI and release runs,
known errors, audit checklist, and retention/access evidence.

