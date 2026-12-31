# QVLx Trace

**An open-source engineering review platform from QVLx Labs, operated by QVLX LLC.**

This plugin for IntelliJ IDEA, RustRover, and CLion links Java, Rust, and C/C++
source elements to requirement identifiers and Jira issues. A project profile selects the
classification vocabulary shown in inspections, gutter icons, the traceability
table, and reports.

## Download and install

The end-user deliverable is one file:

```text
qvlx-trace-0.1.1.zip
```

Install it with **Settings | Plugins | gear | Install Plugin from Disk...** and
restart the IDE. Do not extract the ZIP first. The same ZIP installs in
IntelliJ IDEA, RustRover, and CLion: language features load when the host
provides their optional module.

For setup, annotation usage, scan scope, exports, and troubleshooting, read the
[QVLx Trace User Guide](docs/USER_GUIDE.md).

## Features

- **@Requirements Annotation**: Tag classes, methods, fields, and constructors with requirement IDs
- **Rust and RustRover**: Tag Rust functions, methods, types, traits, constants, and statics with `#[requirements(...)]` or a doc-comment marker
- **C/C++ and CLion Nova**: Tag functions, methods, types, and variables with a dependency-free Doxygen `@requirements(...)` comment marker
- **Jira Integration**: Resolve Jira URLs and open requirements from the trace tables
- **Framework Profiles**: Project presets for DO-178B/C, DO-278A, ISO 26262 (including ASIL decomposition), DO-254, ARP4754/4761, IEC 62304/61508/61511/62061, ISO 13849-1, EN 50126/50128/50129/50716, IEC 60880/61513/62138, ECSS, MIL-STD-882, and project-defined taxonomies
- **Project Settings**: Choose the active standard, define project-specific labels for standards without one universal source-level taxonomy, and configure the Jira base URL
- **Configurable Evidence Policy**: Require classifications and valid external requirement links per project
- **Visual Indicators**: Gutter icons show which code elements have requirements
- **Traceability View**: Tool window displays all requirements across your project
- **Live Compliance Cockpit**: A framework-aware dashboard with readiness visualization, evidence-gap counters, and focused attention filters
- **Bidirectional Trace Matrix**: Navigate from requirements to every implementing source location and back from code to requirement links
- **Review Queue**: Prioritized, policy-driven gaps for missing traces, identifiers, classifications, external links, rationales, and conflicting classifications
- **Deterministic Review Exports**: CSV evidence includes reverse-trace counts, matrix state, framework policy metadata, and formula-safe escaping
- **Trace Baselines**: Persist a project-level SHA-256 fingerprint snapshot and identify new, changed, and removed trace artifacts
- **Flexible Scan Scope**: Include private members, tests, and fields without changing project source
- **Evidence Rationale Policy**: Optionally require every annotation to explain how the implementation satisfies the trace
- **Validation**: Inspections validate Jira links and classification values against the active project profile
- **CSV Export**: Export the currently filtered traceability view for review and downstream processing

## Configure a project

Open **Settings | Tools | QVLx Trace** (on macOS, **Preferences | Tools | QVLx Trace**):

1. Select the framework used by the approved project basis. The default profile is RTCA DO-178C.
2. For Jira, optionally set an HTTPS base URL such as `https://company.atlassian.net`. Jira issue keys in `value` then create `/browse/KEY-123` links automatically. Without a base URL, provide `jiraUrls` explicitly.
3. If a selected standard uses a project-specific scale, enter the approved labels separated by commas, from most critical to least critical. These labels are project configuration, not values prescribed by this plugin.
4. Enable required-classification, required-external-link, and/or implementation-rationale policies if they are part of the approved development plan. These are project policy choices, not claims made by the standard.
5. Apply changes. The editor inspections and an open traceability table refresh.

The framework profile and Jira base URL are stored in the project's `requirements-traceability.xml` configuration file. Review it for team sharing and version control according to project policy. Never put credentials or tokens in this file.

## Usage

Add the annotation API to the Java project being analyzed. The plugin ZIP alone
installs QVLx Trace, but your Java project still needs the annotation type on
its compile path.

```kotlin
dependencies {
    implementation("com.qvlx:qvlx-trace-annotations:0.1.1")
}
```

If the artifact is available in your approved Maven repository:

```xml
<dependency>
  <groupId>com.qvlx</groupId>
  <artifactId>qvlx-trace-annotations</artifactId>
  <version>0.1.1</version>
</dependency>
```

If it is not published to an artifact repository, copy
`annotations/src/main/java/com/qvlx/requirements/Requirements.java` from this
repository into the same package in the consuming Java project.

## Namespace migration

New integrations must import `com.qvlx.requirements.Requirements`.
The annotation artifact retains deprecated compatibility classes for
`io.github.stashakkori.requirements.Requirements` and
`org.example.requirements.Requirements`; existing `classification` and `level` values
continue to be scanned.

The plugin canonicalizes the forms each standard's practitioners write, within the
selected profile only. Matching ignores case, spaces, hyphens, underscores, and dots,
so `ASIL-D`, `asil d`, and `ASILD` are the same value.

| Profile | Accepted examples | Canonical value |
|---|---|---|
| RTCA DO-178B/C | `A`, `Level A`, `Software Level A`, `SW Level A`, `DAL A`, `IDAL A` | `A` |
| RTCA DO-278A | `AL1`, `AL 1`, `Assurance Level 1` | `AL1` |
| RTCA DO-254 | `A`, `DAL A`, `IDAL A`, `Level A`, `Design Assurance Level A` | `A` |
| SAE ARP4754A/B | `A`, `DAL A`, `FDAL A`, `IDAL A`, `Level A` | `A` |
| SAE ARP4761A | `Hazardous`, `HAZ`, `Hazardous/Severe-Major`; `No Effect`, `NSE`, `No Safety Effect` | `Hazardous`, `No Effect` |
| ISO 26262 | `D`, `ASIL D`, `ASIL-D`, `Automotive Safety Integrity Level D`; `QM`, `ASIL QM` | `ASIL D`, `QM` |
| ISO 26262 decomposition | `ASIL B(D)`, `B(D)`, `QM(ASIL D)` | `ASIL B(D)`, `QM(D)` |
| IEC 62304 | `C`, `Class C`, `Safety Class C`, `Software Safety Class C` | `C` |
| SIL profiles | `4`, `SIL 4`, `SIL4`, `Safety Integrity Level 4` | `SIL 4` |
| EN 50128 / 50129 / 50716 | `SIL 0`, `Basic Integrity` | `SIL 0` |
| ISO 13849-1 | `e`, `PL e`, `PLe`, `Performance Level e` | `PL e` |
| MIL-STD-882 | `I`, `1`, `Cat I`, `Category 1`, `Catastrophic` | `I` |

An ISO 26262 decomposition `ASIL X(Y)` or `QM(Y)` is valid when X is not above Y.
It ranks and filters as the decomposed ASIL X, keeps its full notation in the
matrix and exports, and the badge shows X.

Values are never translated between standards. `ASIL D`, for example, is invalid
under a DO-178C profile rather than being treated as software level A. When an
invalid value is a distinctive label of another framework, the inspection names
that framework; bare letters and numbers, whose meaning differs between
standards, never produce that hint.

### Basic Annotation

```java
@Requirements(
    value = "QVLX-SRS-001",
    jiraUrls = "https://qvlx.atlassian.net/browse/KAN-9",
    description = "Demonstrates a scanner requirement with a live trace",
    classification = "A"
)
public double calculateAltitude(double pressure, double temperature) {
    // Implementation
    return 0.0;
}
```

### Multiple Requirements

```java
@Requirements(
    value = {"QVLX-SRS-004", "QVLX-SRS-005"},
    jiraUrls = {
        "https://qvlx.atlassian.net/browse/KAN-7",
        "https://qvlx.atlassian.net/browse/KAN-11"
    },
    description = "Demonstrates multiple live requirement traces",
    classification = "A"
)
public boolean validateSensorData(double[] sensorReadings) {
    // Implementation
    return true;
}
```

### Class-Level Requirements

```java
@Requirements(
    value = {"QVLX-SRS-012", "QVLX-SRS-014"},
    jiraUrls = {
        "https://qvlx.atlassian.net/browse/KAN-19",
        "https://qvlx.atlassian.net/browse/KAN-24"
    },
    description = "Demonstrates class-level live trace aggregation",
    classification = "A"
)
public class FlightController {
    // Class implementation
}
```

### Field Requirements

```java
@Requirements(
    value = "QVLX-SRS-002",
    jiraUrls = "https://qvlx.atlassian.net/browse/KAN-8",
    description = "Demonstrates tracing an optionally scanned field",
    classification = "B"
)
private static final double MAX_ALTITUDE = 50000.0;
```

## Annotation Parameters

- **value**: Requirement IDs or Jira issue keys (e.g., `"REQ-001"`, `"PROJ-123"`, or `{"REQ-001", "PROJ-123"}`)
- **jiraUrls**: Explicit Jira issue URLs; optional when a Jira base URL and issue key are configured
- **description**: Optional description of how the code satisfies the requirements
- **classification**: Value from the selected profile, such as `A`, `ASIL D`, `SIL 3`, or a project-defined label
- **level**: Deprecated compatibility alias for `classification`; existing DO-178 annotations continue to work

For example, after selecting ISO 26262 and setting the Jira base URL:

```java
@Requirements(value = "AUTO-123", description = "Implements the approved braking requirement", classification = "ASIL D")
public void applyBrake() { /* implementation */ }
```

## Rust and RustRover

QVLx Trace traces Rust code in RustRover and in IntelliJ IDEA with the Rust
plugin. Mark items with the `#[requirements(...)]` attribute from the
zero-dependency [`qvlx-trace`](rust/qvlx-trace) crate. The attribute checks its
arguments at compile time and returns the item unchanged, so it adds no code
to the build output. Pin a reviewed `tag` or `rev` of this repository:

```toml
[dependencies]
qvlx-trace = { git = "https://github.com/QVLx-Labs/QVLx-Trace", rev = "<reviewed commit>" }
```

```rust
use qvlx_trace::requirements;

#[requirements(
    value = ["QVLX-SRS-004", "QVLX-SRS-005"],
    jira_urls = [
        "https://qvlx.atlassian.net/browse/KAN-7",
        "https://qvlx.atlassian.net/browse/KAN-11",
    ],
    description = "Demonstrates multiple requirements with live Jira links",
    classification = "A"
)]
pub fn validate_sensor_data(sensor_readings: &[f64]) -> bool {
    // Implementation
    true
}
```

Crates that cannot take a dependency can start a doc-comment line with the
same marker. QVLx Trace reads both forms, but only the attribute is checked by
the compiler:

```rust
/// Flight controller with type-level trace aggregation.
///
/// @requirements("QVLX-SRS-012", "QVLX-SRS-014", classification = "A")
pub struct FlightController;
```

Rust markers differ from the Java annotation as follows:

- The link key is `jira_urls`, and `level` is not accepted.
- Requirement IDs can also be written positionally, before any `key = value`.
- Values must be string or raw string literals; lists use `[...]`.
- Traced items are functions, methods (inherent, trait, and trait impl),
  structs, enums, unions, traits, constants, and statics. Markers on modules,
  `impl` blocks, `use` declarations, and other items are reported by the
  inspection.
- Items without `pub`, or with `pub(self)`, are private; `pub(crate)` and other
  restricted visibilities count as public. The **Fields** scope option includes constants
  and statics. The **Tests** option includes `#[test]` functions, `cfg(test)`
  modules, and files under `tests/` and `benches/`.
- Items declared inside a function body are traced, private, and inherit the
  function's test status, for example `flight_controller::nav::Autopilot::engage::check`.
- Elements are named by Rust path, for example
  `flight_controller::nav::Autopilot::engage` or
  `<flight_controller::nav::Autopilot as Mode>::engage`, using the
  `[package] name` from the nearest `Cargo.toml`.

QVLx Trace reads Rust source lexically. It does not expand macros, evaluate
`cfg` predicates, or follow `#[path]` attributes, so macro-generated items are
not traced. Every marker is either traced or reported: the inspection flags a
marker that is not on a traceable item, such as one on a field, a `let`
statement, a match arm, inside a macro, or inside `cfg_attr`. Inspection quick
fixes work on both marker forms: they change only the marker's arguments and
follow its existing layout. C/C++ documentation markers offer the same
marker-value fixes while preserving comment prefixes.

## C/C++ and CLion Nova

CLion 2025.3+ C/C++ support is dependency-free. Place `@requirements(...)`
on a Doxygen documentation-comment line directly before the declaration:

```cpp
/// @requirements(
///     value = ["QVLX-SRS-034", "QVLX-SRS-035"],
///     jira_urls = "https://qvlx.atlassian.net/browse/KAN-9",
///     description = "Implements the flight-engine start sequence",
///     classification = "A"
/// )
void FlightController::start();
```

The recognized forms are `///`, `//!`, `/** ... */`, and `/*! ... */`. The
grammar is the same as the Rust doc-comment form: positional requirement IDs
come first, followed by `value`, `jira_urls`, `description`, and
`classification`; list values use `[...]`. Plain, encoded, and C++ raw string
literals are accepted. Unsupported targets, malformed arguments, and policy
gaps appear as inspection findings, with source-preserving quick fixes where
the marker can be edited safely.

Functions, methods, classes, structs, unions, enums, and namespace/static
variables are traced. Matching header declarations and source definitions are
merged by qualified name and normalized parameter list. `static` items,
anonymous-namespace items, and private members belong to the **Private** scope;
variables/constants belong to **Fields**; recognized test paths and IDE test
roots belong to **Tests**. Markers on namespaces, aliases, forward
declarations, macros, local variables, statements, lambdas, and recognized
test-framework macros are reported rather than silently skipped.

C/C++ is intentionally lexical because CLion Nova does not expose C/C++ symbol
PSI. QVLx Trace does not expand macros, evaluate preprocessor branches, resolve
overloads semantically, or follow includes. A CMake demo is included in
`cpp/qvlx-trace-example`.

## Features in Action

### 1. Gutter Icons
When you annotate code with `@Requirements`, `#[requirements(...)]`, or an
`@requirements(...)` C/C++ documentation marker, a trace badge appears in the gutter:
- **Hover**: View requirement details in tooltip
- **Click**: Open QVLx Trace and focus the matching element in the tool window
- **Browser navigation**: Click the Jira Links cell in QVLx Trace, or press **Ctrl+L**

### 2. QVLx Trace Tool Window
Open via **View > Tool Windows > Requirements Traceability by QVLx Labs**
(or the bottom toolbar icon). The active content tab is **Trace Workspace**.
- Shows a live readiness ring, framework context, and evidence counters
- Scans all in-scope code elements so missing annotations are visible alongside existing traces
- Supports instant search, coverage/classification filters, attention-only triage, and optional private/test/field scope
- **CSV** and versioned **JSON** export from the same filtered analysis for spreadsheet review and CI/downstream tooling
- **Code Elements** provides filtered item-by-item trace analytics
- **Requirement Matrix** groups all implementations and external links by requirement ID
- **Review Queue** ranks actionable evidence gaps without treating the result as a compliance certification
- Columns identify the next attention item, including missing policy-required classification, link, or rationale
- Columns: Element, Type, Requirements, Jira Links, active framework classification, traceability, and class aggregate
- Click a row to navigate to code or click a Jira Links cell to open the external requirement
- Press **Enter** on a selected row to navigate to code; press **Ctrl+L** to open its external requirement
- Click **Capture baseline** to persist a point-in-time trace snapshot, then review new, changed, and removed elements after source or annotation changes
- Click "Refresh" to rescan the project

### 3. Code Inspections
The plugin validates:
- At least one requirement ID or Jira URL is specified
- Jira URLs match expected format
- Classification belongs to the active framework or project-defined taxonomy
- Required evidence is present according to the selected project policy
- Implementation rationale is present when required by the selected project policy

## Review artifacts

CSV exports include the generation timestamp, active filter and scan scope, framework profile, evidence-policy configuration, classification meaning, traceability state, prioritized attention text, reverse-trace count, matrix state, and baseline change state. Removed baseline artifacts are emitted as explicit rows. Text cells remain protected from spreadsheet formula execution.

JSON evidence exports contain the same filtered artifacts with the complete project reverse-trace matrix, issue priorities, and baseline states in a deterministic, versioned contract. Validate schema version 1 with `src/main/resources/schemas/requirements-traceability-evidence-v1.json`. Treat either output as a point-in-time review artifact, not an immutable audit record, certification result, or tamper-proof electronic record.

Headless CI verification is available without starting the IDE:

```bash
./gradlew verifyTraceEvidence -PtraceEvidence=build/evidence/current.json
./gradlew verifyTraceEvidence -PtraceEvidence=build/evidence/current.json \
  -PtraceBaselineEvidence=build/evidence/previous.json
```

On Windows PowerShell, quote property values containing backslashes:

```powershell
.\gradlew.bat verifyTraceEvidence '-PtraceEvidence=build\evidence\current.json' `
  '-PtraceBaselineEvidence=build\evidence\previous.json'
```

The verifier accepts the versioned JSON contract only, validates report and matrix consistency, and compares artifact content and issue references with the optional baseline. It prints a deterministic text summary. Exit code 0 means valid evidence with no current policy gaps; exit code 1 means valid evidence with policy gaps; exit code 2 means a usage, JSON parse, type, schema, or structural-format failure.

After a successful or policy-gap verification, external report requirements can
navigate to local source when the current project is the matching repository.
The CI Evidence panel supports repository-relative `RustMarker` and
`CppMarker` locations, resolves normal Java/Rust/C/C++ symbol IDs against the
current project scan, and opens the requirement links supplied by the report;
it does not query a remote repository.

When the tool window sees a Java, Rust, or C/C++ source, Cargo manifest,
module-root, or scan-policy change, it marks the current analysis stale,
debounces rapid events, and refreshes in smart mode. Manual **Refresh**, scope
changes, and settings apply remain immediate review controls. Exports and
baselines are unavailable while analysis is stale or refreshing, preventing
publication of mismatched results.

Inspection quick fixes can insert a requirement-ID placeholder, add or canonicalize the active framework classification, migrate legacy Java `level` to `classification`, add a Jira URL or issue-key placeholder when appropriate, and insert an implementation-rationale placeholder. Java annotations and Rust markers offer the same fixes with the same names and placeholders. Review placeholder values before publishing evidence.

## Building the Plugin

```bash
./gradlew buildPlugin
```

The plugin ZIP will be in `build/distributions/`.

## Assurance documentation

Controlled development-tool plans, evidence templates, requirements, trace
matrix, and checklists are indexed in
[`docs/assurance/README.md`](docs/assurance/README.md). They are not a
certification package or completed project-specific evidence.

## Testing

Run the regression suite before packaging:

```bash
./gradlew test
cargo test --manifest-path rust/Cargo.toml --workspace
```

To try the plugin in RustRover, run `./gradlew runRustRover`. It downloads the
RustRover version set by `rustRoverVersion` in `gradle.properties`; pass
`-PrustRoverPath=<installation directory>` to use a local installation instead.
Run `./gradlew runCLion` for CLion Nova, or pass `-PclionPath=<installation
directory>`. Plugin verification covers the IDE versions declared in
`gradle.properties`.

The tests cover framework-specific classification labels and matching, unspecified classifications, table row conversion after sorting, bidirectional trace indexing, policy gaps, deterministic CSV and JSON reports, report-schema escaping, formula protection, and baseline drift detection.

## Compliance model

The plugin treats a standard as a **profile**, not as a promise of certification. A profile supplies a classification vocabulary where the standard defines one. For SOTIF, risk-management, RAMS, nuclear, and space profiles that do not define a universal source-code label, the project owner must configure the approved taxonomy.

Classification ordering is meaningful only within the active profile. The plugin does not translate ASIL, SIL, software level, hazard severity, or mishap severity between frameworks. It also does not derive a criticality from code. An annotation records an externally approved classification for traceability and validation.

The traceability percentage in the UI is an advisory indicator for identifier/link presence, not a completeness or compliance score. CSV reports include the framework ID and evidence-policy metadata and protect text cells from spreadsheet formula execution. They are review artifacts, not electronic signatures or immutable audit records.

## DO-178 compliance notes

This plugin provides the foundation for DO-178 requirements traceability by:
- Linking source code to high-level requirements
- Supporting DO-178 safety levels
- Enabling bidirectional traceability via Jira
- Providing audit trails through version control

For full DO-178 compliance, this should be combined with:
- Requirements management tools (Jira, DOORS, etc.)
- Test management and coverage tools
- Configuration management processes
- Certification authority approval

## Supported Jira URL Formats

- `https://your-domain.atlassian.net/browse/PROJECT-123`
- `https://your-domain/jira/software/projects/PROJECT/issues/PROJECT-123`

## Live Example

The [`examples`](examples) directory is a separate Gradle module that is safe to
open and edit while exercising the plugin. It is compiled during repository
validation but is not bundled as production code in the plugin JAR. Its
[`Example.java`](examples/src/main/java/com/qvlx/requirements/Example.java) uses
live `QVLX-SRS-*` requirement IDs and `qvlx.atlassian.net` Jira links, with
fully traced, partially traced, and uncovered elements for demonstration.
The Rust equivalent is the
[`qvlx-trace-example`](rust/qvlx-trace-example/src/lib.rs) crate; open the
[`rust`](rust) directory in RustRover to exercise it.
The C/C++ equivalent is
[`cpp/qvlx-trace-example`](cpp/qvlx-trace-example); open that directory in
CLion as a CMake project.
The examples are developer assets; the public release provides only the plugin
ZIP.

## Project status

This QVLx Labs project is in pre-1.0 open-source development. APIs and persisted state may evolve, with migrations provided where practical.

QVLx Labs is the product brand. QVLX LLC is the vendor, legal entity, and copyright owner.

## Privacy and trust

The plugin scans project Java PSI data and Rust source text locally. It does not contact Jira or other requirement systems automatically. External-link navigation uses the configured URL in the user's browser. Trace baselines are authenticated with an IDE-local key; copied or modified baselines are marked untrusted and excluded from comparisons.

## License

Copyright 2026 QVLX LLC. Licensed under the Apache License, Version 2.0. See [LICENSE](LICENSE).

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md) and [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).
