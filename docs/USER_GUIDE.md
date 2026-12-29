# QVLx Trace User Guide

## What to download

For normal use, download only:

```text
qvlx-trace-0.1.0-alpha.9.zip
```

Do not extract the ZIP before installation. The examples, verifier, and
verification evidence are maintainer assets and are not required to install or
use the IntelliJ plugin.

The plugin ZIP is the only distributable file needed for installation. To trace
your own Java code, your project must additionally expose the `Requirements`
annotation on its compile path as described below. Rust code needs either the
`qvlx-trace` crate or the dependency-free doc-comment marker. C/C++ code needs
no dependency because its markers are ordinary documentation comments.

## Requirements

- IntelliJ IDEA 2025.1.4.1, the verified host; later IDE versions require
  compatibility verification
- For Rust: RustRover 2025.1.6, the verified Rust host, or IntelliJ IDEA with
  the Rust plugin
- For C/C++: CLion 2025.3+ with Nova
- A Java project, a Rust project with a `Cargo.toml`, or a C/C++ project
- GitHub/Jira access only when you want to open external requirement links

QVLx Trace analyzes Java, Rust, and C/C++ source locally. It does not contact Jira to
fetch requirement content, credentials, status, or descriptions.

## Install

1. Download `qvlx-trace-0.1.0-alpha.9.zip`.
2. In IntelliJ IDEA, RustRover, or CLion, open **Settings | Plugins**.
3. Select the gear icon, then **Install Plugin from Disk...**.
4. Select the downloaded ZIP without extracting it.
5. Restart the IDE when prompted.
6. Confirm **View | Tool Windows | Requirements Traceability by QVLx Labs**
   is available.

## Add the annotation to a Java project

QVLx Trace reads `com.qvlx.requirements.Requirements` annotations from project
source. The annotation must be available on the Java project's compile path.

For a dependency-managed project, use the QVLx Trace annotation artifact when
it is available through your approved artifact repository:

```kotlin
dependencies {
    implementation("com.qvlx:qvlx-trace-annotations:0.1.0-alpha.9")
}
```

For a standalone demo or an environment without an artifact repository, copy
`annotations/src/main/java/com/qvlx/requirements/Requirements.java` from the
QVLx Trace repository into the same package in your project.

## Configure QVLx Trace

Open **Settings | Tools | QVLx Trace**.

1. Select the approved framework profile. A project uses one framework; the
   settings page lists its labels and the other spellings it accepts.
2. Enter project-defined classifications when the profile requires them.
3. Optionally enter the Jira base URL, for example
   `https://qvlx.atlassian.net`.
4. Enable independent policies for classification, external links, and
   implementation rationale as required by the project.
5. Select **Apply**.

Do not put Jira tokens or other credentials in the Jira base URL or project
settings.

## Annotate Java code

```java
import com.qvlx.requirements.Requirements;

@Requirements(
    value = "QVLX-SRS-001",
    jiraUrls = "https://qvlx.atlassian.net/browse/KAN-9",
    description = "Explains how this implementation satisfies the requirement",
    classification = "A"
)
public void run() {
    // implementation
}
```

`value` may contain requirement identifiers or Jira issue keys. `jiraUrls`
accepts explicitly supported HTTPS Jira issue URLs. A configured Jira base URL
can derive links from issue keys. Methods of local and anonymous classes are
traced under their javac names, for example `com.example.Outer$1Local.check()`
and `com.example.Outer$1.run()`.

## Mark Rust code

Add the `qvlx-trace` crate, pinned to a reviewed `tag` or `rev` of the QVLx
Trace repository:

```toml
[dependencies]
qvlx-trace = { git = "https://github.com/QVLx-Labs/QVLx-Trace", rev = "<reviewed commit>" }
```

```rust
use qvlx_trace::requirements;

#[requirements(
    value = "QVLX-SRS-001",
    jira_urls = "https://qvlx.atlassian.net/browse/KAN-9",
    description = "Explains how this implementation satisfies the requirement",
    classification = "A"
)]
pub fn run() {
    // implementation
}
```

The attribute rejects malformed markers at compile time and otherwise leaves
the item unchanged. Without the dependency, start a doc-comment line with the
same marker:

```rust
/// @requirements("QVLX-SRS-001", jira_urls = "https://qvlx.atlassian.net/browse/KAN-9")
pub fn run() {}
```

Use `jira_urls` rather than `jiraUrls`, and string literals only. Markers
apply to functions, methods, structs, enums, unions, traits, constants, and
statics, including those declared inside a function body. The inspection
reports any marker that is not traced, for example one on a field, a `let`
statement, or inside a macro. See the README for the scope and naming rules.

## Mark C/C++ code

C/C++ markers are dependency-free Doxygen comments:

```cpp
/// @requirements(
///     value = ["QVLX-SRS-034", "QVLX-SRS-035"],
///     jira_urls = "https://qvlx.atlassian.net/browse/KAN-9",
///     description = "Implements the flight-engine start sequence",
///     classification = "A"
/// )
void FlightController::start();
```

`///`, `//!`, `/** ... */`, and `/*! ... */` comments are recognized. Put the
marker directly before a free function, member function, class, struct, union,
enum, or namespace/static variable. Requirement IDs may be positional; named
keys are `value`, `jira_urls`, `description`, and `classification`, with list
values written as `[...]`.

Matching declarations and definitions are merged into one trace element. If
only one has a marker, that occurrence is the navigation target; marking both
is an inspection warning. Markers on namespaces, aliases, forward declarations,
local declarations, statements, lambdas, macros, and test-framework macros are
reported as unsupported rather than traced.

The C/C++ analyzer is lexical: it does not expand macros, evaluate
preprocessor conditions, follow includes, or resolve C++ types semantically.
See `cpp/qvlx-trace-example` for a CMake project that can be opened in CLion.

## Use the plugin

### Gutter badge

- Hover over a badge to inspect coverage, classification, requirements, and
  links.
- Click any badge to open QVLx Trace and focus the matching element.

### Tool window

Open **View | Tool Windows | Requirements Traceability by QVLx Labs** and
select the **Trace Workspace** tab.

- **Code Elements**: scan results, search, filters, and source navigation
- **Requirement Matrix**: reverse trace from each requirement to implementing
  elements
- **Review Queue**: missing or conflicting trace evidence
- **Jira Links**: open the selected external requirement
- **Capture baseline**: save the current local trace fingerprint
- **Refresh**: request a new scan

Use **Enter** to navigate to code and **Ctrl+L** to open the selected external
link.

## Scan scope

The default scan excludes private members, fields, and tests. Enable each
category in the tool window only when it belongs in the review scope. The
selected scope is included in exports. For Rust, fields means constants and
statics, and tests include `#[test]` functions, `cfg(test)` modules, and files
under `tests/` and `benches/`. Rust items declared inside a function body are
private and belong to the tests scope when the function does; marked ones
still show a gutter badge outside the scan scope.
For C/C++, **Private** includes `static` free items, anonymous-namespace items,
and private members. **Fields** includes namespace-scope and static-member
variables/constants. **Tests** includes IDE test roots plus conventional
`test/`, `tests/`, and `unittest/` paths and test filenames.

## Export

Use **CSV** for spreadsheet review and **JSON** for machine verification or
downstream tooling. Exports are blocked while the analysis is stale or a scan
is incomplete.

Reports are point-in-time review artifacts. They do not certify implementation
correctness, compliance, or tool qualification.

## Troubleshooting

### The plugin is installed but no badge appears

- Confirm the project uses Java, Rust in RustRover or an IDE with the Rust
  plugin, or C/C++ in CLion Nova 2025.3+.
- Confirm the annotation's fully qualified name is
  `com.qvlx.requirements.Requirements`.
- For Rust, confirm the marker is `#[requirements(...)]`,
  `#[qvlx_trace::requirements(...)]`, or a doc-comment line starting with
  `@requirements(`, and that it is not produced by a macro. A marker the
  scanner cannot trace shows an inspection warning that gives the reason.
- For C/C++, confirm the marker is in a supported Doxygen comment, starts a
  comment line, and is directly attached to a traced declaration.
- Confirm the source is in a project/module content root.
- Open **QVLx Trace** and select **Refresh**.
- Wait for IntelliJ indexing to finish.

### A Jira link is rejected

Supported links use recognized HTTPS browse paths without user-info, query,
or fragment:

```text
https://company.atlassian.net/browse/PROJECT-123
https://company/jira/software/projects/PROJECT/issues/PROJECT-123
```

### A classification is invalid

The value must belong to the active framework profile or project-defined
labels. Case, spaces, hyphens, and underscores do not matter, and common
forms such as `DAL A`, `ASIL-D`, `SIL3`, and the ISO 26262 decomposition
`ASIL B(D)` are accepted where the framework uses them. If the value belongs
to another framework, the message names it; change the framework in
**Settings | Tools | QVLx Trace** if that framework applies. QVLx Trace does
not translate classifications between frameworks.

### A scan is stale

Wait for the automatic refresh or select **Refresh**. Export and baseline
actions remain unavailable until the analysis is current.
