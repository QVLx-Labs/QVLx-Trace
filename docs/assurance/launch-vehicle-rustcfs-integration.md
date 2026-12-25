# Launch-Vehicle / Moon / rustcfs Integration Guide

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-RCF-001 |
| Revision | 0.1 |
| Status | Planning guide; implementation evidence unavailable |
| Owner | TBD |
| Approver | TBD applicant/system authority |

## Purpose

Define a non-runtime trace/evidence integration concept for a launch vehicle and
lunar mission with the separately identified `QVLx-Labs/rustcfs` repository.

## Scope and evidence status

Current repository observation: the specified rustcfs repository contains a
README only. No Rust source, crate manifest, cFS boundary, build, tests,
interfaces, target mapping, or assurance data are present. Therefore this guide
defines assumptions and blocked decisions; it does not claim that QVLx can
currently scan or integrate with rustcfs.

QVLx itself scans Java PSI. A cFS or Rust source trace is not an evidenced
plugin capability.

## Roles

| Role | Placeholder responsibility |
|---|---|
| Mission/system authority | [TBD] approve mission modes, requirements, and system boundary |
| Launch-vehicle owner | [TBD] define vehicle evidence and interfaces |
| Lunar mission owner | [TBD] define Moon evidence and allocation |
| cFS/rustcfs owner | [TBD] define runtime services, Rust implementation, and API |
| Tool/evidence owner | [TBD] select/report traces and record limitations |
| Verification/assurance | [TBD] independently test and approve integration evidence |

## Proposed Moon-only and Launch-vehicle-only modes

These labels are **trace/evidence selection modes**, not implemented QVLx UI
toggles, target modes, flight configurations, cFS applications, or assurance
levels.

| Mode | Required meaning | Evidence selection rule |
|---|---|---|
| Moon-only | Review evidence allocated to the lunar mission/ground or lunar platform configuration [TBD] | Include only artifacts whose approved requirement/configuration identifiers match the Moon evidence set |
| Launch-vehicle-only | Review evidence allocated to the launch vehicle and ascent/vehicle configuration [TBD] | Include only artifacts whose approved requirement/configuration identifiers match the launch-vehicle evidence set |

Controls to be defined [TBC]:

- selection metadata source and naming convention;
- whether modes are mutually exclusive or composable;
- a neutral "all approved mission evidence" mode;
- behavior for untagged/shared requirements and code;
- exported mode identifier/hash and required reviewer attestation;
- handling of requirements that allocate to both mission and vehicle.

The current plugin supports search, coverage, classification, attention, and
scan-scope filters, but does not infer Moon or Launch-vehicle ownership and has
no mission toggle. Until implemented, mission selection should occur in the
controlled evidence preparation step and be independently checked. A UI
classification must never be used as a substitute for mission allocation.

## cFS boundary

The intended assurance boundary is:

```text
approved launch/mission requirements
        |
controlled trace metadata / evidence identifiers
        |
QVLx development review (Java or externally supplied evidence)
        |
NOT A TARGET RUNTIME INTERFACE
        |
cFS applications/services <-> rustcfs implementation <-> platform
```

QVLx shall not be assumed to run as a cFS application, cFS tool, telemetry
consumer, scheduler, memory service, table service, event service, software bus
participant, or safety monitor. A runtime cFS/rustcfs interface does not exist in
the QVLx repository.

## Capability and interface assumptions

All following items require confirmation and are not current evidence:

- rustcfs intends to implement cFS-compatible APIs: [TBC];
- required cFS version/API set and ABI/FFI boundary: [TBD];
- Rust toolchain/version, memory model, unsafe-code policy, and dependencies:
  [TBD];
- target OS/hardware/endianness/addressing/concurrency model: [TBD];
- Moon and launch-vehicle software sharing, deployment, or partitioning:
  [TBD];
- code path from requirements to Rust functions/tests/build artifacts:
  [TBD];
- runtime messages, events, tables, commands, health, timing, and failures:
  [TBD];
- test infrastructure, simulators, hardware-in-loop, and coverage: [TBD];
- source annotation or separate evidence adapter for Rust traces: [TBD].

## Inputs and outputs

Inputs: approved mission allocation matrix, system/software requirements,
rustcfs/cFS interface specification, source/test/build IDs, target
configuration, and external trace adapter. Outputs: mode-scoped review exports,
coverage gaps, verifier summary, and independent target-integration records.
QVLx output alone is not target evidence.

## Test approach

After rustcfs implementation and contracts exist:

1. Confirm that each mode includes exactly the approved requirement/artifact
   set, including shared and cross-mode cases.
2. Validate trace IDs from the source/evidence adapter to external requirements.
3. Verify malformed/missing mode metadata is rejected, not silently omitted.
4. Independently test cFS command/message/service compatibility at the runtime
   boundary using project-approved harnesses.
5. Exercise target scheduling, startup, shutdown, reset, fault, message, timing,
   resource, and Moon/vehicle configuration cases outside QVLx.
6. Verify target-specific coverage and multicore/interference evidence under
   [CAST-32A guidance](cast32a-applicability-guidance.md), if applicable.
7. Run `verifyTraceEvidence` on any produced schema-v1 report; independently
   review that valid/no-gap status does not establish runtime correctness.

## Acceptance criteria

Mode acceptance requires an approved allocation oracle, explicit handling of
shared/unclassified items, exported evidence identity, independent mode-set
comparison, and no assumption that mode selection changes runtime behavior.
Integration acceptance additionally requires authoritative rustcfs/cFS
contracts, implementation and test evidence, target configuration, and system
review.

## Limitations and blocked work

**Blocked now:** Rust scanning, cFS compatibility, runtime integration, API
mapping, generated trace metadata, launch/mission behavior, flight-hardware
tests, target coverage, timing/multicore analysis, and integration qualification.
These cannot proceed as QVLx claims until the rustcfs repository contains
reviewable implementation/contracts/evidence.

No Moon-only or Launch-vehicle-only behavior is promised by this package. The
intended modes do not establish partitioning, isolation, command routing, or
flight authorization.

## Records

Retain mission-mode definition/approval, allocation inventory, rustcfs revision
and design, cFS contracts, interface/test data, target config, trace exports,
verifier results, independent review, discrepancies, deviations, and applicant
disposition.

