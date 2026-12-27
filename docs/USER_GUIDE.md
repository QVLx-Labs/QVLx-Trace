# QVLx Trace User Guide

## What to download

For normal use, download only:

```text
qvlx-trace-0.1.0-alpha.2.zip
```

Do not extract the ZIP before installation. The examples, verifier, and
verification evidence are maintainer assets and are not required to install or
use the IntelliJ plugin.

The plugin ZIP is the only distributable file needed for installation. To trace
your own Java code, your project must additionally expose the `Requirements`
annotation on its compile path as described below.

## Requirements

- IntelliJ IDEA 2025.1.4.1, the verified host; later IDE versions require
  compatibility verification
- A Java project
- GitHub/Jira access only when you want to open external requirement links

QVLx Trace analyzes Java source locally. It does not contact Jira to fetch
requirement content, credentials, status, or descriptions.

## Install

1. Download `qvlx-trace-0.1.0-alpha.2.zip`.
2. In IntelliJ IDEA, open **Settings | Plugins**.
3. Select the gear icon, then **Install Plugin from Disk...**.
4. Select the downloaded ZIP without extracting it.
5. Restart IntelliJ IDEA when prompted.
6. Confirm **View | Tool Windows | Requirements Traceability by QVLx Labs**
   is available.

## Add the annotation to a Java project

QVLx Trace reads `com.qvlx.requirements.Requirements` annotations from project
source. The annotation must be available on the Java project's compile path.

For a dependency-managed project, use the QVLx Trace annotation artifact when
it is available through your approved artifact repository:

```kotlin
dependencies {
    implementation("com.qvlx:qvlx-trace-annotations:0.1.0-alpha.2")
}
```

For a standalone demo or an environment without an artifact repository, copy
`annotations/src/main/java/com/qvlx/requirements/Requirements.java` from the
QVLx Trace repository into the same package in your project.

## Configure QVLx Trace

Open **Settings | Tools | QVLx Trace**.

1. Select the approved framework profile.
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
can derive links from issue keys.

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
selected scope is included in exports.

## Export

Use **CSV** for spreadsheet review and **JSON** for machine verification or
downstream tooling. Exports are blocked while the analysis is stale or a scan
is incomplete.

Reports are point-in-time review artifacts. They do not certify implementation
correctness, compliance, or tool qualification.

## Troubleshooting

### The plugin is installed but no badge appears

- Confirm the project uses Java.
- Confirm the annotation's fully qualified name is
  `com.qvlx.requirements.Requirements`.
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
labels. QVLx Trace does not translate classifications between frameworks.

### A scan is stale

Wait for the automatic refresh or select **Refresh**. Export and baseline
actions remain unavailable until the analysis is current.
