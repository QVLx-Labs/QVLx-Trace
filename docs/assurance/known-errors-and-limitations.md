# Known Errors and Limitations

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-KEL-001 |
| Revision | 0.1 |
| Status | Baseline inventory; project update required |
| Owner | TBD |
| Approver | TBD |

## Purpose

Make current capability limits visible for tool-use and qualification decisions.

## Scope

Evidence-observable limitations of version `0.1.0-alpha.2`/current unreleased
repository behavior. This is not a claim that the list is exhaustive; project
issue data and release-specific investigation are required.

## Roles, inputs, and outputs

Tool owner [TBD] updates errors, QA/verifier [TBD] assesses impact, and
applicant [TBD] accepts or rejects use. Inputs are tests, defects, source
review, release notes, and project operation. Output is a dispositioned error
list and change trigger.

## Known limitations

| ID | Limitation | Impact/workaround | Classification |
|---|---|---|---|
| KEL-001 | Java PSI only; Kotlin/C/C++/Rust target code is not scanned. | Use a different/tool-specific analyzer or external trace evidence. | Scope |
| KEL-002 | Generated classes named/annotated as generated and common synthetic methods are omitted; other generated forms may require review. | Confirm scan coverage against project inventory. | Detection |
| KEL-003 | Scan defaults exclude private members, test classes, and fields unless selected. | Record and review scan scope in every report. | Configuration |
| KEL-004 | URL support is limited to recognized HTTPS Jira browse/project issue paths; the tool does not fetch requirement content or status. | Validate external records separately. | Interface |
| KEL-005 | Readiness/traceability percentages summarize identifier/link state and policy gaps, not correctness/completeness/compliance. | Do not use as a certification metric. | Interpretation |
| KEL-006 | Classification labels are supplied/selected externally; the tool does not derive or translate safety classifications. | Confirm approved taxonomy and meaning. | Interpretation |
| KEL-007 | Local HMAC baseline trust does not transfer to another IDE trust store and is not a signature or immutable audit record. | Use controlled artifact retention and independent hashes. | Evidence |
| KEL-008 | Baseline fingerprints cover trace metadata, not target source body behavior or every source dependency. | Keep target verification independent. | Coverage |
| KEL-009 | JSON exports can be intentionally filtered at artifact level while retaining full-project matrix references. | Interpret summary artifact count and full matrix separately. | Data |
| KEL-010 | The verifier checks internal report consistency and policy issues, not truth of requirement links, rationale, or implementation. | Perform independent engineering review. | Verification |
| KEL-011 | CI currently tests/builds/verifies the plugin and uploads artifacts; it does not call `verifyTraceEvidence` on a project export. | Add project-approved evidence step and gate before relying on it. | Pipeline |
| KEL-012 | The public release publishes only the plugin ZIP; examples, verifier, annotations, and verification evidence remain engineering artifacts. | Retain internal evidence separately from the end-user download. | Release |
| KEL-013 | UI exports and settings depend on IntelliJ version/Psi behavior; only declared platform version is evidenced by repository configuration. | Reverify any supported-host change. | Environment |
| KEL-014 | No runtime, target compiler, multicore, timing, memory, or interference analysis is performed. | Obtain target-specific evidence. | Assurance boundary |

## Applicability and acceptance criteria

For each error, record exact tool version, reproduction/trigger, safety/use
impact, detection, workaround, status, release restriction, owner, and accepted
disposition. A project may rely on the tool only after these entries are
reviewed and included in risk/qualification decisions.

## Records

Issue links, reproduction logs, change/deviation decisions, release notes,
qualified version limits, verifier evidence, applicant disposition, and
reverification triggers. Reassess at every source, dependency, IDE, schema, or
workflow baseline change.
