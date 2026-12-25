# QVLx Requirements Traceability Assurance Documentation

| Field | Value |
|---|---|
| Document ID | QVLX-ASSR-000 |
| Revision | 0.1 |
| Status | Controlled draft template package |
| Owner | TBD |
| Approver | TBD |

## Purpose

This directory provides a reviewable planning and evidence package for the
QVLx Requirements Traceability IntelliJ plugin as a **development tool**.
It organizes product-grounded requirements and templates for a project that
may need to evaluate the tool. It is not a certification package, an approval,
or completed project-specific evidence.

## Scope

The package covers the Java/IntelliJ plugin, annotation API, CSV/JSON exports,
and standalone trace-evidence verifier in this repository. It does not cover
airborne, spaceflight, medical, automotive, rail, or other target runtime
software. Java 21 and IntelliJ IDEA 2025.1.4.1 are the evidenced development
platforms; all other target environments are out of scope.

## Roles

| Role | Placeholder responsibility |
|---|---|
| Product owner | [TBD] scope and claims |
| Development lead | [TBD] implementation and technical evidence |
| Verification lead | [TBD] test and tool-evaluation results |
| QA/configuration owner | [TBD] records, audits, baselines, and releases |
| Applicant/project authority | [TBD] applicability, disposition, and acceptance |

## Document set

| Area | Document |
|---|---|
| Control and claims | [Tool scope and claims](tool-scope-and-claims.md), [Known errors and limitations](known-errors-and-limitations.md) |
| Lifecycle plans | [SDP](software-development-plan.md), [SVP/STP](verification-plan.md), [QAIP/SQAP](quality-assurance-plan.md), [SCMP](configuration-management-plan.md) |
| Product definition | [SRS/TOR](software-requirements-specification.md), [SDD](software-design-description.md), [ICD](interface-control-document.md) |
| Tool evaluation | [PSAC/tool accomplishment summary](psac-tool-accomplishment-summary-template.md), [Qualification plan](tool-qualification-plan-template.md), [Qualification report](tool-qualification-report-template.md) |
| Standards disposition | [DO-178C lifecycle/compliance matrix](do178c-compliance-matrix.md), [CAST-32A applicability](cast32a-applicability-guidance.md) |
| Pipeline and release | [CI/DevSafeOps guide](ci-devsafeops-pipeline-guide.md), [Release evidence checklist](release-evidence-checklist.md), [Configuration audit checklist](configuration-audit-checklist.md) |
| Execution records | [Test report](test-report-template.md), [Change/deviation form](change-deviation-form.md), [Requirement-test trace matrix](requirement-test-trace-matrix.csv) |
| Integration | [Launch vehicle/rustcfs guide](launch-vehicle-rustcfs-integration.md) |

## Inputs and outputs

**Inputs:** repository source, unit tests, Gradle configuration, JSON schema,
workflows, released artifacts, and project decisions recorded as TBD/TBC.

**Outputs:** controlled templates, requirements, trace links, checklists, and
record forms. Completion of a template creates a separate project record and
must identify its revision, result, evidence location, reviewer, and approver.

## Applicability and acceptance criteria

A project should use a document only after its project/applicant owners define
the applicable standards, tool service history, tool qualification need,
configuration, operational environment, and acceptance authority. At minimum:

1. all placeholders are resolved or explicitly retained as TBD/TBC;
2. every product claim cites repository evidence;
3. every verification statement identifies repeatable evidence;
4. dispositions are reviewed independently as required by project policy; and
5. approval language does not imply authority approval or certification.

## Limitations and records

These documents do not reproduce proprietary standards, establish equivalence
between frameworks, provide electronic signatures, or prove immutability. The
plugin's exports are review artifacts, and local HMAC baselines are only
IDE-local tamper-evidence. Project records should retain hashes, locations,
review history, tool version, and access controls in the selected controlled
repository.

## Evidence basis

- User behavior: [`../../README.md`](../../README.md)
- Plugin extension boundary: [`../../src/main/resources/META-INF/plugin.xml`](../../src/main/resources/META-INF/plugin.xml)
- JSON contract: [`../../src/main/resources/schemas/requirements-traceability-evidence-v1.json`](../../src/main/resources/schemas/requirements-traceability-evidence-v1.json)
- CI: [`../../.github/workflows/ci.yml`](../../.github/workflows/ci.yml)
- Release: [`../../.github/workflows/release.yml`](../../.github/workflows/release.yml)
- Contribution controls: [`../../CONTRIBUTING.md`](../../CONTRIBUTING.md)

Back to [project README](../../README.md).

