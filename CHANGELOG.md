# Changelog

## Unreleased

- Restored the stable plugin ID for alpha.1 upgrade compatibility, added the
  QVLx Labs website link to the plugin description, and clarified tool-window
  branding versus workspace content.
- Routed every gutter marker through the traceability table, including private
  fields and test sources, with bounded refresh and no false warning for JDK or
  library sources.
- Added source navigation from imported CI evidence to artifact paths and lines.

## 0.1.0-alpha.4

- Added imported CI evidence source navigation and retained the reliable gutter
  table-navigation fixes from alpha.3.

## 0.1.0-alpha.3

- Restored reliable gutter-row navigation across linked, private, field, test,
  filtered, external, and refreshed scan targets.

## 0.1.0-alpha.2

- Rebranded the IntelliJ plugin as QVLx Trace while retaining the stable annotation package, settings storage, and version 1 evidence contract.
- Added PSI-backed scanner and inspection regression tests, normalized validated Jira URLs, strengthened CSV formula protection, and rejected duplicate JSON object fields.
- Added platform fixture coverage for settings XML persistence, quick fixes, and tool-window registration.
- Made verification evidence generation compatible with the Gradle configuration cache.
- Made gutter clicks consistently open QVLx Trace and updated bundled examples with live KAN Jira links.
- Moved the live demo into a separate `examples` Gradle module so demo classes are not shipped in the plugin JAR.
- Added a plugin-only release path and an end-user installation, quick-start, and troubleshooting guide.
- Added deterministic, versioned JSON evidence exports and a JSON Schema contract for downstream review and CI integration.
- Added a standalone Gradle/CLI verifier with structural checks, deterministic baseline diffs, and policy-aware exit codes.
- Added source-preserving inspection quick fixes for requirement IDs, classifications, Jira evidence, and implementation rationales.
- Added debounced automatic Java/module refresh with smart-mode gating, stale-state messaging, and stale-scan result protection.

## 0.1.0-alpha.1

- Added framework-configurable requirement annotations and inspections.
- Added Jira URL resolution and source navigation.
- Added live traceability analytics, filters, bidirectional requirement matrix, and review queue.
- Added locally authenticated trace baselines with change and removal reporting.
- Added deterministic, formula-safe CSV exports.
- Added keyboard navigation and stale-scan protection.
- Added a standalone annotation artifact and Apache-2.0 project licensing.
