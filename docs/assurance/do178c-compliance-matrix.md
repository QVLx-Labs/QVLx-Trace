# DO-178C Lifecycle / Compliance Matrix Template

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-D178-001 |
| Revision | [TBD] |
| Status | Template — no compliance determination |
| Owner | [TBD] |
| Approver | [TBD applicant/project authority] |

## Purpose

Organize project/applicant disposition of development-tool evidence against a
DO-178C project lifecycle. This table deliberately summarizes activity topics
without reproducing proprietary standard text.

## Scope

Project: [TBD]. Software level(s): [TBD]. Applicable edition/supplements:
[TBD]. Tool/service/version: [TBD]. QVLx supports trace review as a development
tool only and is not the target airborne software. Compliance and approval
remain project/applicant/authority determinations.

## Roles, inputs, and outputs

Applicant owner [TBD], tool owner [TBD], verification reviewer [TBD], QA/CM
[TBD], authority interface [TBD]. Inputs: project plans, standards basis, source
and evidence records, SRS/SDD/ICD, qualification rationale. Output: approved
dispositions and linked records.

## Matrix

| Matrix ID | Lifecycle topic | QVLx-relevant capability/limit | Project evidence | Project disposition | Applicant disposition | Open action |
|---|---|---|---|---|---|---|
| D178-01 | Planning basis and tool use | [TBD: define exact export/verifier function] | PSAC/SDP/TQP | [TBD] | [TBD] | [TBD] |
| D178-02 | Software requirements capture | Annotated Java and marked Rust trace IDs; no requirements authoring authority | SRS/reviews | [TBD] | [TBD] | [TBD] |
| D178-03 | Requirements-to-design trace | Matrix/reverse trace supports review; source annotations are assertions | SRS/SDD/matrix | [TBD] | [TBD] | [TBD] |
| D178-04 | Design and interface control | SDD/ICD; tool not target runtime | SDD/ICD | [TBD] | [TBD] | [TBD] |
| D178-05 | Coding evidence | Scans Java PSI and lexical Rust source, not all languages/source-body correctness | source/export | [TBD] | [TBD] | [TBD] |
| D178-06 | Integration and compatibility | IntelliJ IDEA/RustRover with Java/Rust only; target integration out of scope | verifier/build results | [TBD] | [TBD] | [TBD] |
| D178-07 | Requirements-based verification | Existing unit/verifier tests; project test evidence required | STP/report | [TBD] | [TBD] | [TBD] |
| D178-08 | Structural/code review | UI queue and links are review aids, not tests or coverage proof | review records | [TBD] | [TBD] | [TBD] |
| D178-09 | Tool qualification basis | Applicant decides tool criterion/method from exact use and error detection | TQP/TQR | [TBD] | [TBD] | [TBD] |
| D178-10 | Configuration/status control | Version/tag/hash/workflow and settings must be retained | SCMP/audit | [TBD] | [TBD] | [TBD] |
| D178-11 | Quality/process assurance | QA audits and independent controls [TBC] | QAIP/audits | [TBD] | [TBD] | [TBD] |
| D178-12 | Change/problem control | Baseline diff and verifier find report changes; target impact requires review | change forms/diff | [TBD] | [TBD] | [TBD] |
| D178-13 | Accomplishment/release | CI/release checklist supports evidence collection, not approval | PSAC/release | [TBD] | [TBD] | [TBD] |
| D178-14 | Multicore analysis, if applicable | QVLx does not analyze multicore target behavior | CAST-32A record | [TBD] | [TBD] | [TBD] |

## Acceptance criteria

Every applicable row names authoritative project evidence, rationale, owner, and
accepted residual risk. "Supported", "applicable", or "not applicable" alone is
insufficient; the exact tool function and independent detection control must be
stated.

## Limitations and records

The plugin's profile label "DO-178C" only supplies vocabulary. It does not
establish a lifecycle process or compliance. Preserve matrix revision,
authoritative standard/project basis [TBC], review minutes, approval, evidence
index, deviations, and rework record.

