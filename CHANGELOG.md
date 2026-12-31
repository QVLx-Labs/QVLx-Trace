# Changelog

## Unreleased

## 0.1.1 — 2026-12-30

- Fixed C/C++ declaration/definition identity for top-level `const` value
  parameters, internally linked C++ `const`/`constexpr` variables, and braced
  lambda initializers so false or duplicate trace elements are not produced.
- Fixed Rust gutter navigation for mutually exclusive `cfg` alternatives.
- Removed Java false-positive generated/synthetic name heuristics while
  preserving actual synthetic-element filtering.
- Added Java gutter support for annotated and uncovered constructors,
  interfaces, and annotation types.
- Restored source navigation for normal Java/Rust/C++ symbol IDs from imported
  QVLx Trace evidence reports by resolving them through the current project
  scan.

## 0.1.0 — 2026-12-29

First official release for IntelliJ IDEA, RustRover, and CLion.

- Added CLion Nova C/C++ tracing with dependency-free Doxygen comment markers,
  lexical scanning, declaration/definition merging, gutter coverage, name
  highlighting, marker inspection and quick fixes, tool-window integration,
  exports, and path-safe `CppMarker:` CI evidence navigation.
- Added CLion plugin verification, a `runCLion` development task, and a CMake
  example packaged with the live examples.
- Rust items declared inside function bodies are now traced, named below the
  function path (for example `crate::module::run::check`), private, and in the
  tests scope when the function is a test.
- Every Rust marker is now either traced or reported. The inspection names the
  reason for markers on fields, variants, statements, match arms, inside macro
  invocations, and inside `cfg_attr`, which were previously skipped silently.
- Rust gutters, highlighting, and the inspection ignore the Rust fragments
  RustRover injects into `macro_rules!` bodies and doc tests, so the editor
  never shows a badge for an item the scan does not trace.
- Java methods of local and anonymous classes are now scanned and named like
  javac (`Outer$1Local.check()`, `Outer$1.run()`). Previously a local-class
  method appeared as `null.check()` and anonymous-class methods were missing.
- Classification matching ignores case and separators (`ASIL-D`, `SIL3`,
  `dal_a`) and accepts each standard's customary forms: `DAL A` and `IDAL A`
  for DO-178B/C, `FDAL`/`IDAL` for ARP4754, `Software Safety Class C` for
  IEC 62304, `HAZ`/`NSE` for ARP4761, `Cat I`/`1` for MIL-STD-882, and
  `Basic Integrity` for railway SIL 0.
- Added ISO 26262 ASIL decomposition (`ASIL B(D)`, `QM(D)`): valid when the
  decomposed ASIL is not above the original, ranked and filtered as the
  decomposed ASIL, with the notation kept in the matrix and exports.
- Added RTCA DO-278A (AL1–AL6) and ISO 13849-1 (PL a–e) profiles.
- An invalid classification now names the framework that defines it, for
  example `'ASIL D' is defined by ISO 26262`; ambiguous values such as `A` or
  `3` never produce this hint.
- Messages keep acronyms ("An ASIL is required", "Use the canonical ASIL"),
  the settings page lists each framework's labels and accepted spellings, and
  MIL-STD-882 badges show `1`–`4` so category III no longer looks like I.
  DO-278A badges show the level number.
- Added inspection quick fixes for Rust markers, with the same names and
  placeholders as the Java fixes. They edit only the marker's arguments, in
  attribute and doc-comment form, and follow its layout.
- Aligned the Rust type gutter tooltip with the Java class tooltip.
- Added a gold `#FFD700` logo variant for dark themes; light themes keep the
  black logo.
- Added RustRover support: `#[requirements(...)]` and `/// @requirements(...)`
  markers on Rust functions, methods, types, traits, constants, and statics
  appear in gutter coverage, highlighting, the marker inspection, the trace
  matrix, and exports. Rust is read lexically without the Rust plugin's PSI.
- Added the zero-dependency `qvlx-trace` Rust crate, whose attribute checks
  marker arguments at compile time, and a Rust example crate mirroring the
  Java example.
- Made Java support an optional plugin module and added a language-neutral
  source-scanner extension point, so the plugin installs in IDEs without Java.
- Added RustRover plugin verification and a `runRustRover` Gradle task.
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
