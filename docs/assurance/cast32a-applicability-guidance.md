# CAST-32A Applicability and Multicore Guidance

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-C32-001 |
| Revision | 0.1 |
| Status | Applicability template; not compliance evidence |
| Owner | TBD |
| Approver | TBD applicant/project authority |

## Purpose

Guide a project in deciding whether multicore considerations are applicable and
what evidence remains outside QVLx.

## Scope, roles, inputs, and outputs

Scope: tool use in a project with any multicore or shared-resource target.
Applicant/system assurance [TBD] owns architecture and applicability; software/
hardware/platform teams [TBD] supply target evidence; QVLx tool owner [TBD]
documents only source-trace/review use. Inputs: approved target architecture,
resource allocation, execution/timing model, interference hazards, and project
standard basis. Output: project applicability/disposition and evidence links.

## Applicability decision

| Question | Project answer/evidence |
|---|---|
| Is target execution on multicore hardware? | [TBD] |
| Which cores, partitions, workloads, interrupts, caches, buses, memories, I/O, or shared devices interact? | [TBD] |
| Is multicore interference/degradation bounded and verified? | [TBD] |
| Are resource allocation, mitigation, scheduling, and monitoring requirements allocated and traced? | [TBD] |
| Does the tool provide or replace any required target evidence? | Must be “no” unless separately demonstrated; QVLx does not perform such analysis |
| Applicable CAST/position-paper revision and applicant disposition? | [TBD/TBC] |

QVLx is not a multicore analyzer. It cannot demonstrate timing, determinism,
worst-case execution, cache/bus/memory contention, partition isolation, shared
resource control, core synchronization, or robust interference containment.
Annotations may point to approved requirements, but the plugin cannot prove
those requirements are satisfied.

## Guidance for trace/evidence use

1. Use project-approved identifiers to trace multicore requirements to source
   and test artifacts; do not infer architecture from UI classifications.
2. Keep target evidence (model, measurements, analysis, tests, configuration,
   mitigation, assumptions) external and linked by controlled identifiers.
3. Review conflicts/unlinked identifiers, but do not equate a zero-gap export
   with interference closure.
4. Include processor/core/hardware/OS/compiler/configuration identifiers in the
   project record because they are outside the QVLx JSON schema.
5. Use the optional mission modes in
   [launch-vehicle/rustcfs integration](launch-vehicle-rustcfs-integration.md)
   only to select evidence, not as runtime partitioning or containment controls.

## Acceptance criteria

Applicability is accepted when authoritative architecture/evidence exists,
external multicore objectives are dispositioned by the applicant, tool limits
are recorded, and the qualification/use statement explicitly distinguishes
trace support from target assurance.

## Limitations and records

This is guidance, not authoritative standard text or an approval. Records:
applicability rationale, system/hardware/OS/software configurations, multicore
requirements and tests, timing/interference results, deviations, tool evidence,
independent review, and authority/applicant disposition.

