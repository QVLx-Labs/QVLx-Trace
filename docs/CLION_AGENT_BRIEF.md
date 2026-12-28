# QVLx Trace — CLion (C/C++) Agent Brief

Handoff for the agent that adds C and C++ support to QVLx Trace for CLion.
It records the state of the repository at commit `4ce3aa2` (plugin
`0.1.0-alpha.8`), how the existing Java and Rust support is built, what CLion
does and does not offer plugins, and the decisions the user must make before
implementation starts.

Facts below were checked against the source tree, the built plugin, CI, and
JetBrains documentation on 2026-12-28. Items marked **VERIFY** were not
observable without a running CLion and must be confirmed in the Phase 0 spike.

---

## 1. Mission

Add C and C++ requirement tracing to QVLx Trace so that, in CLion, a user can
mark C/C++ declarations with requirement IDs, Jira links, a classification,
and a rationale, and get the same experience as Java in IntelliJ IDEA and Rust
in RustRover:

- gutter coverage/classification badges and name highlighting,
- an inspection with quick fixes for malformed markers and policy gaps,
- rows in the QVLx Trace tool window (matrix, review queue, baselines),
- CSV/JSON evidence exports and baseline drift detection.

The plugin already installs in CLion today. The built descriptor has
`<idea-version since-build="251" />` with no `until-build`, and its only
required dependency is `com.intellij.modules.platform`. What is missing is a
C/C++ language module: CLion currently shows an empty trace workspace for C/C++
code.

---

## 2. Working agreements with the user

These are standing preferences of the repository owner (@STashakkori):

1. **Increment `pluginVersion` in `gradle.properties` with every code change**,
   so each build the user tests is identifiable. It is `0.1.0-alpha.8` now; the
   next change makes it `0.1.0-alpha.9`.
2. **Work in the user's existing checkout**, not a fresh clone, and stage the
   changes so they appear in the IDE's Git view. The current checkout is
   `C:\Users\sinat\RustroverProjects\untitled` (remote
   `https://github.com/QVLx-Labs/QVLx-Trace.git`, branch `main`).
3. **Commit and push yourself.** The Git identity is configured globally
   (`STashakkori <4257899+STashakkori@users.noreply.github.com>`) and push
   access to `origin` works. Commit style is `<type>: <imperative summary>`
   (`feat:`, `fix:`, `docs:`, `chore:`, `refactor:`).
4. **Ask before design decisions** (section 9 lists them). Ask one question at
   a time, with a recommended option first.
5. Keep replies short. Report what changed, how it was verified, and the new
   version number.

---

## 3. Environment on this machine

| Item | State |
|---|---|
| OS | Windows; PowerShell |
| Installed IDEs | IntelliJ IDEA 2025.2.4, RustRover 2026.3.3. **CLion is not installed.** |
| JDK for Gradle | `JAVA_HOME` is not set. Use `C:\Program Files\JetBrains\IntelliJ IDEA 2025.2.4\jbr` (Java 21). |
| Gradle wrapper | 8.14.3. It fails to start on Java 25 (the RustRover 2026.3.3 JBR) with the message `25.0.5.1`. |
| Rust | `cargo` present. The MSVC linker (`link.exe`) is missing, so use the GNU toolchain: `cargo +stable-x86_64-pc-windows-gnu ...` |

Plugin development happens in **IntelliJ IDEA** (Kotlin + Gradle). CLion is
only the *target*: run it as a sandbox through a Gradle `runCLion` task (to be
added, see section 11) or install the built ZIP into a CLion installation.
JetBrains: "Plugin projects for CLion can be developed using IntelliJ IDEA."

### Verified commands

```powershell
$env:JAVA_HOME = "C:\Program Files\JetBrains\IntelliJ IDEA 2025.2.4\jbr"

# All Gradle tests (root + annotations + trace-evidence-verifier)
.\gradlew.bat test --console=plain -q

# Targeted plugin tests: qualify with ':' or the :annotations module fails with
# "No tests found for given includes"
.\gradlew.bat :test --tests "com.qvlx.requirements.RustTraceParserTest" --console=plain -q

# Rust marker crate and example
cargo +stable-x86_64-pc-windows-gnu test --manifest-path rust/Cargo.toml --workspace --locked --target-dir "$env:TEMP\qvlx-cargo-gnu"

# Full CI-equivalent build (slow: verifyPlugin downloads the target IDEs)
.\gradlew.bat clean :annotations:test :examples:compileJava :trace-evidence-verifier:test :trace-evidence-verifier:jacocoTestReport test jacocoTestReport verifyPlugin :annotations:build :trace-evidence-verifier:distZip buildPlugin packageExamples generateEvidenceManifest
```

---

## 4. Current state

- `main` = `origin/main` = `4ce3aa2` ("feat: add RustRover tracing and refine
  framework profiles"). CI run #25 passed every step, including
  `verifyPlugin` against IntelliJ IDEA Community 2025.1.4.1 and RustRover
  2025.1.6.
- The newest tag and GitHub release is `v0.1.0-alpha.4`. Everything after it is
  under `## Unreleased` in `CHANGELOG.md`.
- Java support (PSI-based) and Rust support (lexical) are complete.

Known loose ends, not blockers:

- The Marketplace description in `src/main/resources/META-INF/plugin.xml`
  says "for IntelliJ IDEA and RustRover" and lists only "DO-178B/C, ISO 26262,
  IEC 62304, IEC 61508/61511, EN 50128". The code has 26 profiles
  (`ComplianceFrameworks.kt`). Update it when C/C++ support is added.
- Plugin verification covers only IntelliJ IDEA 2025.1.4.1 and RustRover
  2025.1.6 (`build.gradle.kts`, `pluginVerification`; documented as KEL-013).
- The framework profiles were deliberately **kept distinct**: DO-178B and
  DO-178C behave the same in use but record different editions in evidence;
  DO-278A (AL1–AL6) and DO-254 (DAL wording) behave differently. Do not merge
  them.

---

## 5. Architecture you plug into

```
plugin.xml (core, requires only com.intellij.modules.platform)
 ├─ settings: RequirementsComplianceConfigurable / RequirementsComplianceSettings
 ├─ tool window: RequirementsToolWindowFactory → RequirementsToolWindowContent
 ├─ extension point: com.qvlx.requirements.traceSourceScanner (TraceSourceScanner, dynamic)
 ├─ optional qvlx-java.xml  ← com.intellij.modules.java   (Java PSI scanner, gutter, annotator, inspection)
 ├─ optional qvlx-rust.xml  ← com.jetbrains.rust           (lexical Rust scanner, gutter, annotator, inspection)
 └─ optional qvlx-cpp.xml   ← <CLion plugin/module ID>     ← YOU ADD THIS
```

### 5.1 Contracts

`TraceSourceScanner` (`src/main/kotlin/com/qvlx/requirements/TraceSourceScanner.kt`):

```kotlin
interface TraceSourceScanner {
    fun scan(project: Project, config: RequirementsScanner.ScanConfig): List<RequirementsScanner.CodeElementInfo>
    /** Returns whether a change to [path] can alter this scanner's results. */
    fun isRelevantPath(path: String): Boolean
}
```

`scan` runs inside a smart-mode, non-blocking read action. The facade
aggregates every registered scanner (`RequirementsScanner.kt:69-76`):

```kotlin
fun scanProject(project: Project, config: ScanConfig = ScanConfig()): List<CodeElementInfo> =
    TraceSourceScanner.EP_NAME.extensionList.flatMap { it.scan(project, config) }
fun isRelevantSourcePath(path: String): Boolean =
    TraceSourceScanner.EP_NAME.extensionList.any { it.isRelevantPath(path) }
```

`ScanConfig` (`RequirementsScanner.kt:19-27`): `includePrivateMethods`,
`includeTestClasses`, `includeFields` (default `false`), `includeInnerClasses`
(default `true`). The UI labels are **Private**, **Tests**, **Fields**.

`CodeElementInfo` (`RequirementsScanner.kt:29-50`). A scanner must fill every
field:

| Field | Meaning |
|---|---|
| `psiElement: PsiElement` | Rust passes the `PsiFile` (no item PSI) |
| `elementPointer: SmartPsiElementPointer<out PsiElement>` | Rust uses `createSmartPsiFileRangePointer(psiFile, TextRange(start, end))` |
| `virtualFile`, `startOffset`, `endOffset` | full item range, marker included |
| `elementName` | display name, e.g. `Engine::start()` |
| `elementType` | kind label, e.g. `Function`, `Method`, `Struct` |
| `fullyQualifiedName` | stable naming input |
| `hasRequirements` | a marker is present |
| `requirementIds`, `jiraUrls`, `requirementLinks` | evidence; use `RequirementsScanner.resolveRequirementLinks` |
| `level`, `description` | classification and rationale |
| `coverage`, `criticality` | from `RequirementsCoverageCalculator` |
| `parentClassName` | grouping for type-level aggregation |

`RequirementsScanner.liveNavigationRange` already handles `SmartPsiFileRange`
pointers (`RequirementsScanner.kt:78-87`), so file-range pointers navigate
correctly with no core change.

### 5.2 Identity and exports

- Stable ID = `"${elementType}:${fullyQualifiedName}"`
  (`RequirementsToolWindowContent.kt:1017-1018`). It keys baselines, the
  matrix, and exports. Renaming changes the ID.
- `TraceArtifact` (`TraceabilityModel.kt:25-41`), the CSV columns, and the JSON
  schema (`src/main/resources/schemas/requirements-traceability-evidence-v1.json`)
  have **no language field**. Element kinds and names must be unambiguous on
  their own.
- `calculateClassCoverage` groups entries whose `elementType` is exactly
  `"Method"` by `parentClassName` (`RequirementsScanner.kt:89-116`). If C++
  member functions use `"Method"`, class aggregation in the tool window works
  with no core change.
- The baseline context string includes `framework=<id>`, the labels, the
  policies, and the scan flags (`RequirementsToolWindowContent.kt:1047-1062`).
  Adding a scanner does not change it.

### 5.3 Refresh and threading

- VFS bulk events → `isRelevantSourceChange` → `RequirementsScanner.isRelevantSourcePath`.
  Debounced automatic refresh plus manual refresh
  (`RequirementsToolWindowContent.kt:642-706`).
- Scans run through `ReadAction.nonBlocking(...).inSmartMode(project)` with
  committed documents, then finish on the EDT (`:711-742`).
- Your `isRelevantPath` must return `true` for every C/C++ source/header
  extension and for any build file you read (Rust also returns `true` for
  `Cargo.toml`).

### 5.4 Imported CI evidence navigation

`CiEvidenceNavigation.kt` makes only one external stable-ID format navigable:
`RustMarker:<repository-relative-path>:<one-based-line>:<role>`, with strict
path safety (no absolute paths, traversal, drive prefixes, or unsafe
characters; `:69-98`). Java-style kinds (`Annotation, Class, Constructor, Enum,
Field, Interface, Method, Package`) and Rust symbol kinds produce "unsupported"
messages (`:19-37`, `:114-126`). No generator for `RustMarker:` IDs exists in
this repository; only `CiEvidenceNavigation` and its tests reference it. If C++
reuses `Class`/`Method`/`Enum` kinds, the "Java-style stable ID" message
becomes wrong for C++ IDs. Decide (section 9, D9) whether to add a
`CppMarker:` form or generalise it.

### 5.5 Shared helpers a language module should reuse

- `RequirementsCoverageCalculator.calculateCoverageFromAnnotation(ids, resolvedUrls)`,
  `CriticalityLevel.fromString(value, profile)`, `CriticalityLevel.aggregate(...)`.
- `RequirementsLinks.resolve(project, ids, explicitUrls)` (Jira key → URL using
  the configured base URL).
- `RequirementsAnnotationQuickFixLogic` messages (`RequirementsAnnotationInspection.kt:179-230`):
  `classificationRequiredMessage`, `canonicalClassificationMessage`,
  `undefinedClassificationMessage` (which names other frameworks that define a
  value), `addClassificationFixName`, `classificationFixes`.
- `RequirementsCoverageIcon(coverage, criticality)` for gutter badges, and
  `RequirementsHighlightStyle.REQUIREMENTS_BACKGROUND` for name highlighting.
- `ComplianceFrameworks` / `RequirementsComplianceSettings.profile()` for the
  active classification profile.

### 5.6 Hard rules from the codebase

- **Core and language modules must not reference Java plugin classes.**
  `gradle/plugin-verifier-ignored-problems.txt` whitelists only the Java classes
  used by `qvlx-java.xml`. CLion, like RustRover, has no Java plugin.
- **Do not compile against CLion/Nova classes.** The Rust module does not
  compile against the Rust plugin: it registers by language ID string in XML
  and finds files by extension. Do the same for C/C++, so the build keeps
  compiling against IntelliJ IDEA Community only and the IntelliJ/RustRover
  verification stays clean.
- PSI access only in read actions, never on the EDT (`CONTRIBUTING.md`).
- Treat exports and persisted state as untrusted input.
- Keep wording advisory: the plugin supports review and does not certify
  compliance (`CONTRIBUTING.md`, `docs/assurance/tool-scope-and-claims.md`).

---

## 6. The Rust module is your template

Rust support reads source text lexically and never touches Rust PSI. CLion
Nova gives plugins no C/C++ PSI (section 7), so C/C++ must follow the same
pattern.

| Rust file | Responsibility | C/C++ counterpart (suggested) |
|---|---|---|
| `RustTraceParser.kt` | Lexer, item parser, marker grammar, `Result(items, strayMarkers, problems)` | `CppTraceParser.kt` |
| `RustTraceNaming.kt` | Qualified, display and parent names; module path from file layout | `CppTraceNaming.kt` |
| `RustTraceFiles.kt` | Cached per-file analysis (`CachedValuesManager`), `itemNamedBy(leaf)`, `CrateLocator`, `evidence(...)`, injected-fragment exclusion | `CppTraceFiles.kt` |
| `RustRequirementsScanner.kt` | `TraceSourceScanner`: `FilenameIndex.getAllFilesByExt(project, "rs", projectScope)`, scope filter, duplicate-name suffixes, builds `CodeElementInfo` | `CppRequirementsScanner.kt` |
| `RustMarkerRules.kt` | Policy findings (`Policy(profile, requireClassification, requireExternalLink, requireRationale, jiraBaseUrl)`) and fix names | Reuse by extracting a shared marker model, or `CppMarkerRules.kt` |
| `RustMarkerQuickFixes.kt` | Text-range quick fixes (`SetArgument`, `AppendRequirementId`) that keep layout and doc prefixes; commits via `PsiDocumentManager` | Reuse or `CppMarkerQuickFixes.kt` |
| `RustRequirementsMarkerInspection.kt` | File-level `LocalInspectionTool.checkFile` | `CppRequirementsMarkerInspection.kt` |
| `RustRequirementsLineMarkerProvider.kt` | Gutter badge on the item-name leaf; type-level aggregation of public, non-test methods | `CppRequirementsLineMarkerProvider.kt` |
| `RustRequirementsHighlightingAnnotator.kt` | Highlights the name of a marked item | `CppRequirementsHighlightingAnnotator.kt` |
| `META-INF/qvlx-rust.xml` | Registers inspection, line markers, annotator (all `language="Rust"`) and the scanner | `META-INF/qvlx-cpp.xml` |
| `inspectionDescriptions/RustRequirementsMarker.html` | Inspection description | `CppRequirementsMarker.html` |
| `rust/qvlx-trace` (proc-macro crate) | Compile-time validation of `#[requirements]`, item unchanged | Optional header (section 8.1), only if the macro form is chosen |
| `rust/qvlx-trace-example` | Live example | `cpp/qvlx-trace-example` (CMake), if wanted |

Rust registration (`qvlx-rust.xml`) is the pattern to copy:

```xml
<localInspection language="Rust" shortName="RustRequirementsMarker"
                 displayName="Rust requirements marker validation" groupName="QVLx Trace"
                 enabledByDefault="true" level="WARNING"
                 implementationClass="com.qvlx.requirements.RustRequirementsMarkerInspection"/>
<codeInsight.lineMarkerProvider language="Rust" implementationClass="com.qvlx.requirements.RustRequirementsLineMarkerProvider"/>
<annotator language="Rust" implementationClass="com.qvlx.requirements.RustRequirementsHighlightingAnnotator"/>
<!-- in the com.qvlx.requirements namespace: -->
<traceSourceScanner implementation="com.qvlx.requirements.RustRequirementsScanner"/>
```

### 6.1 Rust behaviour worth mirroring

- **Marker grammar.** Positional string IDs first, then `key = value`. The keys
  are exactly `value`, `jira_urls`, `description`, `classification`; only
  `value` and `jira_urls` take `[...]` lists. `jiraUrls` gives
  `"Unknown requirements key 'jiraUrls'; use 'jira_urls' in Rust"`; `level`
  gives `"'level' is not supported in Rust markers; use 'classification'"`.
  Duplicate keys, a positional ID plus `value`, missing commas, and
  non-literal values are reported (`RustTraceParser.kt:1143-1256`). IDs and
  URLs are trimmed, de-duplicated, and empty entries dropped.
- **Every marker is either traced or reported.** Markers on untraced
  constructs (modules, `impl`, `use`, fields, statements, inside macro
  invocations, inside `cfg_attr`) become stray markers with a specific message.
- **Lexical limits are documented, not hidden:** no macro expansion, no `cfg`
  evaluation, `cfg` variants get name suffixes (KEL-015, KEL-016).
- **Duplicate names** get `[cfg(<predicate>)]` suffixes when all duplicates
  have distinct cfg text, otherwise `#1`, `#2` in path/offset order
  (`RustRequirementsScanner.kt:108-128`).
- **Scope mapping:** non-`pub` (or `pub(self)`) is private; `const`/`static`
  are "fields"; `#[test]`, `cfg(test)`, `tests/`, `benches/` and IDE test roots
  (`TestSourcesFilter`) are "tests"; types are always included.
- **Gutter:** shown for marked items and for unmarked public, non-test items
  (not traits). A type's badge averages its public, non-test methods in the
  same file and module (thresholds: 90% full, 25% partial; KEL-018).
- **Injected fragments are ignored:**
  `if (InjectedLanguageManager.getInstance(file.project).isInjectedFragment(file)) NOTHING_TRACED`
  (`RustTraceFiles.kt:24-33`).
- **Gutter anchoring depends on token leaves.** `RustTraceFiles.itemNamedBy`
  accepts only a PSI leaf (`element.firstChild == null`) whose text range is
  exactly the item name. This is the biggest CLion risk (section 7).

### 6.2 Rust tests (the model for C/C++ tests)

- Plain JUnit 5 (no IDE): `RustTraceParserTest` (14 tests),
  `RustMarkerRulesTest` (5), `RustMarkerQuickFixTest` (5).
- `RustRequirementsScannerFixtureTest` (6 tests) runs in a **Java-only test
  IDE where `.rs` files are plain text**. It uses
  `IdeaTestFixtureFactory.createLightFixtureBuilder(...)` and
  `fixture.addFileToProject(...)`, and calls the inspection directly:
  `RustRequirementsMarkerInspection().checkFile(file, InspectionManager.getInstance(project), false)`.
  The same approach works for `.c`/`.cpp`/`.h` files with no CLion in the test
  classpath.

---

## 7. CLion platform facts

From the JetBrains SDK docs
(<https://plugins.jetbrains.com/docs/intellij/clion.html>, updated
25 November 2026):

- "Since CLion 2025.3, CLion Nova — the C/C++ language engine based on the
  ReSharper C++ engine — is enabled by default. Since CLion 2026.2, the
  previous Classic engine is no longer bundled with the IDE distribution."
- "Nova performs C/C++ code analysis in a separate backend process and does not
  expose a frontend PSI model. Apart from the file type and language above (and
  basic traversal via `com.jetbrains.rider.cpp.fileType.psi.CppElement`), there
  is no replacement for the Classic frontend APIs." There are no symbols, types
  or resolve APIs.
- Nova classes: `com.jetbrains.rider.cpp.fileType.CppFileType`, `CppLanguage`,
  `psi.CppFile`. Classic classes (`com.jetbrains.cidr.lang.OCLanguage`,
  `OCFile`, ...) now live in the Marketplace plugin `com.intellij.cidr.lang` and
  are deprecated.
- A CLion plugin declares `com.intellij.modules.clion` or the `com.intellij.clion`
  plugin dependency. Gradle: `clion("<version>")` +
  `bundledPlugin("com.intellij.clion")`; IntelliJ Platform Gradle Plugin type
  `IntelliJPlatformType.CLion`.
- CLion is free for non-commercial use.

Consequences:

1. **The C/C++ parser must be lexical**, exactly like Rust. No semantic
   resolution: no overload resolution, no macro expansion, no `#include`
   following.
2. `sinceBuild = "251"` means CLion 2025.1–2025.2 users run the **Classic**
   engine by default (different language ID), while 2025.3+ users run **Nova**.
   Decide which engines to support (section 9, D7).
3. Nova's C++ engine is shared with Rider (`com.jetbrains.rider.cpp`). Rider
   support is possible later but out of scope unless the user asks.
4. The Rust plugin (`com.jetbrains.rust`) can be installed in CLion, and
   `qvlx-rust.xml` already says it loads there. This is **not verified**: add
   it to the CLion smoke test.

---

## 8. Phase 0 — spike in a real CLion (do this first)

Do not design the gutter or inspection until these questions are answered in a
CLion 2025.3+ sandbox (Nova). Record the answers in the PR description and in
`docs/assurance/software-design-description.md`.

| # | Question | Why it matters |
|---|---|---|
| S1 | Language ID (`file.language.id`) and file type name for `.c`, `.cpp`, `.cc`, `.cxx`, `.h`, `.hpp`, `.inl`? Do `.h` files map to C++? **VERIFY** | XML registration uses the ID string |
| S2 | Does a Nova `PsiFile` have token-level leaves? (Leaf count; leaf at the caret on a function name; `firstChild == null`; exact name text range?) **VERIFY** | The Rust gutter anchors on name leaves |
| S3 | Do `codeInsight.lineMarkerProvider`, `annotator` and `localInspection` registered for that language ID actually run on Nova files? **VERIFY** | Decides the editor-integration design |
| S4 | Does `FilenameIndex.getAllFilesByExt(project, "cpp", GlobalSearchScope.projectScope(project))` return project sources and exclude `cmake-build-*` and system/library headers? **VERIFY** | Scanner file discovery |
| S5 | Does `TestSourcesFilter.isTestSources` recognise CMake test targets or directories? **VERIFY** | Tests scope |
| S6 | Which plugin/module ID is present to gate `qvlx-cpp.xml`: `com.intellij.clion`, `com.intellij.modules.clion`, or both? Is it absent in IntelliJ IDEA and RustRover? **VERIFY** | Optional descriptor gating |
| S7 | Does the Rust plugin install in this CLion, and do Rust markers work there? **VERIFY** | Claimed in `qvlx-rust.xml` comment |
| S8 | (Only if Classic is in scope) Same questions with the Classic engine plugin in a 2025.1/2025.2 CLion. **VERIFY** | Older-CLion support |

A temporary diagnostic action answers S1–S2 quickly. Remove it before
committing. The API names are standard platform APIs; compile-check them:

```kotlin
class DumpPsiAction : AnAction("QVLx: Dump PSI at Caret") {
    override fun actionPerformed(e: AnActionEvent) {
        val file = e.getData(CommonDataKeys.PSI_FILE) ?: return
        val editor = e.getData(CommonDataKeys.EDITOR) ?: return
        var leaves = 0
        file.accept(object : PsiRecursiveElementWalkingVisitor() {
            override fun visitElement(element: PsiElement) {
                if (element.firstChild == null) leaves++
                super.visitElement(element)
            }
        })
        val leaf = file.findElementAt(editor.caretModel.offset)
        Messages.showInfoMessage(e.project, buildString {
            appendLine("language=${file.language.id} fileType=${file.fileType.name}")
            appendLine("viewProviderLanguages=${file.viewProvider.languages.map { it.id }}")
            appendLine("psiFile=${file.javaClass.name} children=${file.children.size} leaves=$leaves")
            appendLine("leaf=${leaf?.javaClass?.name} type=${leaf?.node?.elementType} text='${leaf?.text}' range=${leaf?.textRange}")
        }, "QVLx PSI dump")
    }
}
```

For S3, temporarily register an `annotator` for the discovered language ID
that adds one `HighlightSeverity.INFORMATION` annotation on the file, plus a
`localInspection` whose `checkFile` returns one problem. Then check that both
appear in the editor.

### Fallbacks if S2/S3 fail

- **No name leaves:** anchor gutter icons through an `Annotator` or
  `ExternalAnnotator` with `newAnnotation(...).range(nameRange).gutterIconRenderer(renderer)`,
  which accepts an arbitrary `TextRange` instead of a leaf element.
- **Language-scoped inspections don't run on Nova files:** report the same
  findings from an annotator/external annotator, with quick fixes as
  `IntentionAction`s (`withFix`). Keep the rules in shared code so only the
  delivery changes.

---

## 9. Decisions to confirm with the user before coding

Ask these one at a time. Recommendations are marked **(Rec)**.

**D1 — Marker syntax.** C has no annotations.
- (a) **(Rec)** Comment marker only, mirroring the Rust doc-comment form. No
  dependency, works in C89+/C++98+, and is friendly to coding standards:
  ```c
  /// @requirements("QVLX-SRS-012", "QVLX-SRS-014", classification = "A")
  void engine_start(void);

  /**
   * Starts the engine.
   * @requirements("QVLX-SRS-012", description = "Start sequence per SRS")
   */
  void engine_start(void);
  ```
- (b) Comment marker **plus** an optional empty variadic macro from a tiny header:
  ```c
  #include "qvlx/trace.h"   /* #define QVLX_REQUIREMENTS(...)   (expands to nothing) */
  QVLX_REQUIREMENTS("QVLX-SRS-012", classification = "A")
  void engine_start(void);
  ```
  It survives comment stripping and is visible to the compiler, but C cannot
  validate it at compile time (unlike the Rust proc macro). MISRA C:2012
  Directive 4.9 (advisory) discourages function-like macros. It needs C99 or
  C++11 for variadic macros.
- (c) Not recommended: `[[qvlx::requirements(...)]]`. GCC (`-Wattributes`),
  Clang (`-Wunknown-attributes`) and MSVC (C5030) warn on unknown attributes,
  which breaks `-Werror` builds, and C needs C23.

**D2 — Which comments count.** Doxygen styles only (`///`, `//!`, `/** */`,
`/*! */`), or also plain `//` and `/* */`? Doxygen warns about the unknown
`@requirements` command unless the project defines an alias; plain comments
avoid that. The marker must start a comment line, like Rust.

**D3 — Keys.** **(Rec)** Identical to Rust: positional IDs, `value`,
`jira_urls`, `description`, `classification`; lists in `[...]`; `level`
rejected. String literal forms: plain, `u8`/`L`/`u`/`U` prefixes, and C++11 raw
strings `R"(...)"`. Note that a URL contains `//`. Check whether that matters
for the user's coding standard (MISRA C:2012 Rule 3.1 covers `//` and `/*`
inside comments); Jira keys plus the configured base URL avoid URLs in comments
entirely.

**D4 — Traced item kinds.** **(Rec)**
- Traced: free functions; member functions (in-class and out-of-line
  `A::B::f`, constructors, destructors, operators); `class`, `struct`,
  `union`, `enum`/`enum class`; namespace-scope and static-member variables
  (the **Fields** scope, `const`/`constexpr` as constants).
- Reported as stray: namespaces, `typedef`/`using` aliases, `#define`, forward
  declarations (`class Foo;`), `friend` declarations, locals, statements,
  lambdas, markers inside macro definitions.

**D5 — Declaration vs definition.** A function is often declared in a header
and defined in a `.cpp`/`.c`. **(Rec)** One trace element per entity, merged
by the scanner across files on qualified name plus normalised parameter types.
The marker may sit on either the declaration or the definition. Both marked is
an inspection warning. The navigation target is the marked one.

**D6 — Naming and element types.**
- C++: `ns::Class::method(int, const std::string&)`. Parameter types are
  needed because of overloading, as in Java; strip parameter names and
  defaults, normalise whitespace, strip template arguments.
- C: external-linkage functions use their plain name. Internal-linkage items
  (`static`, anonymous namespace) are prefixed with the project-relative path,
  e.g. `src/engine.c::helper()`.
- Duplicates in mutually exclusive `#if` branches get `[#if <cond>]` suffixes;
  otherwise `#1`, `#2`.
- Element types: **(Rec)** reuse `Function`, `Method`, `Class`, `Struct`,
  `Union`, `Enum`, `Variable`, `Constant`. `Method` gives class aggregation for
  free (section 5.2). Update `CiEvidenceNavigation` messages, which currently
  call `Class`/`Method`/`Enum` IDs "Java-style". The alternative is
  language-prefixed kinds (`CppFunction`), which avoid all collisions but read
  worse in reports.
- No package prefix? Rust prefixes the Cargo package. A C/C++ equivalent would
  be the CMake `project()` name, which is fragile to read lexically.
  **(Rec)** no prefix.

**D7 — Engines and versions.** **(Rec)** Support Nova (CLion 2025.3+) only;
the C/C++ module simply stays inactive on older CLion. Alternatively, also
register for the Classic language ID if the S8 spike shows it works.

**D8 — Test scope.** **(Rec)** Paths `test/`, `tests/`, `unittest/`; file
names `*_test.*`, `*_tests.*`, `test_*.*`, `*Test.cpp`, `*Tests.cpp`;
`TestSourcesFilter`. Test-framework macros (GoogleTest `TEST`/`TEST_F`/`TEST_P`,
Catch2 `TEST_CASE`/`SCENARIO`, doctest, Boost.Test `BOOST_AUTO_TEST_CASE`,
CppUTest, Unity `test_*`) are macro invocations. Trace them as test items or
report markers on them as stray?

**D9 — External CI evidence IDs.** Add `CppMarker:<path>:<line>:<role>` next
to `RustMarker:`, generalise to `SourceMarker:`, or leave it out for now?

**D10 — Examples and CI.** Add a CMake example under `cpp/` to
`packageExamples`? Compile it in CI (the `windows-latest` runner has MSVC)?
Add CLion to `verifyPlugin` (makes CI slower, because it downloads CLion)?
**(Rec)** yes to `verifyPlugin`, and an example without a CI compile step at
first.

---

## 10. Proposed design (defaults, pending section 9)

### 10.1 Lexer (`CppTraceParser.lex`)

It must correctly skip and classify:

- `//` and `/* */` comments, including line continuations `\` + newline
  inside `//` comments;
- string and char literals with escapes, encoding prefixes, C++11 raw strings
  (`R"delim(...)delim"`), and digit separators (`1'000`);
- preprocessor lines: `#` at line start, through continuations; record
  `#if/#ifdef/#ifndef/#elif/#else/#endif` nesting with condition text;
- `<...>` after `template` (angle matching with `>>`), `::`, `->`, `...`;
- digraphs are rare and may be ignored. Document it if so.

Never treat `//` inside a string as a comment, or `"` inside a comment as a
string. This is the most common lexical bug; test it first.

### 10.2 Item parser

- Scopes: `namespace X {}`, `namespace X::Y {}`, `inline namespace`, anonymous
  namespaces; `extern "C" { }` and `extern "C++" { }` are transparent (unlike
  Rust's `extern` blocks); class/struct/union bodies with access sections
  (default `private` for `class`, `public` for `struct`/`union`).
- Declarations: skip decl-specifiers and attributes (`[[...]]`,
  `__attribute__((...))`, `__declspec(...)`, `alignas(...)`), export macros
  (`MYLIB_API` and similar all-caps identifiers), `template<...>`, `requires`
  clauses, trailing return types, `noexcept(...)`, `override`/`final`,
  `= default`/`= delete`/`= 0`, constructor initializer lists, and function
  bodies (brace-matched).
- Distinguish function declarations, function pointers and variables
  lexically. Accept that some "most vexing parse" cases are ambiguous, and
  document them as a KEL.
- `#if` branches: parse every branch; do not evaluate conditions; record the
  condition stack on each item.
- Markers attach to the next declaration. A blank line, or anything other
  than more comments/attributes/`template<...>`, between marker and
  declaration is a decision; Rust attaches across doc comments and attributes
  only.

### 10.3 Scope mapping (ScanConfig)

| Construct | Mapping |
|---|---|
| `static` free function/variable, anonymous namespace | private |
| Class member under `private:` | private |
| `public:` / `protected:` members, external-linkage free items | public (non-private) |
| Namespace-scope variables, static data members | **Fields** |
| Types | always included (like Java classes and Rust types) |
| Test paths/macros (D8) | **Tests** |
| Out-of-line member definitions | visibility from the merged in-class declaration (D5). If none was found, public; record this as a KEL |

### 10.4 Scanner

- Enumerate files with `FilenameIndex.getAllFilesByExt(project, ext, GlobalSearchScope.projectScope(project))`
  for `c, h, cc, cpp, cxx, c++, hh, hpp, hxx, h++, ipp, tpp, inl, ixx, cppm`
  (finalise the list after S1/S4). Sort by path for deterministic output, and
  call `ProgressManager.checkCanceled()` per file.
- Cache per-file parse results with `CachedValuesManager`, keyed on the
  `PsiFile` (copy `RustTraceFiles.analysis`), excluding injected fragments.
- Merge declaration and definition (D5), then make names unique (D6), then
  build `CodeElementInfo` with `createSmartPsiFileRangePointer`.
- `isRelevantPath`: all extensions above (case-insensitive), plus
  `CMakeLists.txt` only if you read it.

---

## 11. Build, run and CI changes

`gradle.properties`:

```properties
# CLion used by runCLion and verifyPlugin. Pass -PclionPath=<install dir> to run a local installation instead.
clionVersion=<a CLion 2025.3+ release, so Nova is the default engine>
```

`build.gradle.kts` (mirror the RustRover entries):

```kotlin
pluginVerification {
    ides {
        create("IC", "2025.1.4.1")
        create(IntelliJPlatformType.RustRover, providers.gradleProperty("rustRoverVersion"))
        create(IntelliJPlatformType.CLion, providers.gradleProperty("clionVersion"))
    }
}

intellijPlatformTesting {
    runIde {
        register("runCLion") {
            val localCLion = providers.gradleProperty("clionPath")
            if (localCLion.isPresent) {
                localPath = file(localCLion.get())
            } else {
                type = IntelliJPlatformType.CLion
                version = providers.gradleProperty("clionVersion")
            }
        }
    }
}
```

Also:

- Add `.run/Run CLion with Plugin.run.xml`, a copy of
  `.run/Run RustRover with Plugin.run.xml` with task `runCLion`.
- In `plugin.xml`, add
  `<depends optional="true" config-file="qvlx-cpp.xml"><ID from S6></depends>`,
  and update the description ("IntelliJ IDEA, RustRover and CLion", the C/C++
  marker bullet, and the full framework list).
- Update `changeNotes` in `build.gradle.kts`.
- The ignore list in `gradle/plugin-verifier-ignored-problems.txt` should not
  need changes if the C/C++ module uses only platform APIs. If the CLion
  verification reports new unresolved classes, fix the code rather than
  widening the list.
- CI (`.github/workflows/ci.yml`) already runs `verifyPlugin`; the new IDE is
  picked up automatically. Add a CMake compile step only if D10 says so.
- Release (`.github/workflows/release.yml`) is a manual dispatch with an
  existing annotated tag; no change is needed.

---

## 12. Testing strategy

1. **Parser unit tests** (`CppTraceParserTest.kt`, plain JUnit 5). Cover:
   lexer traps (`//` in strings, `"` in comments, raw strings, continuations,
   char literals, digit separators); every marker form and every grammar error
   message; item kinds; access sections; `static` and anonymous namespaces;
   `extern "C"`; templates; overloads; operators; constructors/destructors;
   out-of-line definitions; `#if` branches; stray markers (namespace, alias,
   `#define`, forward declaration, statement, inside a macro).
2. **Rules and quick-fix tests** (plain JUnit 5), mirroring
   `RustMarkerRulesTest` and `RustMarkerQuickFixTest`, including layout
   preservation for `///` and `/** */` comment prefixes.
3. **Fixture tests** (`CppRequirementsScannerFixtureTest.kt`), copying
   `RustRequirementsScannerFixtureTest`. In the Java-only test IDE, `.cpp`
   files are plain text. Test that the scanner is not registered in that IDE;
   scanning, naming and scope; header/source merge; the navigation range;
   inspection findings via `checkFile`; and quick fixes editing in place.
4. **Unchanged suites must stay green**, especially every Rust and Java test.
   Extracting shared marker code must not change Rust messages.
5. **Manual CLion smoke test** (`runCLion`, Nova). On a CMake project with
   `.c`, `.cpp` and `.h` files: gutter badges and tooltips, name highlighting,
   inspection warnings and quick fixes, tool window rows/filters/matrix,
   navigation from rows, CSV/JSON export, baseline capture and drift, refresh
   after edits, `cmake-build-*` excluded. With the Rust plugin installed, check
   that Rust and C++ coexist (S7).
6. Run `.\gradlew.bat test`, then the CI-equivalent command (section 3), before
   pushing.

---

## 13. Documentation and assurance updates

`CONTRIBUTING.md` requires updating the controlled assurance package when
requirements, reports, settings, evidence or claims change.

| File | Update |
|---|---|
| `README.md` | Scope statement (lines 5–8, 20–21), Features list (line 31), new section "C and C++ in CLion" after "Rust and RustRover" (line 198), building/testing notes, live example |
| `docs/USER_GUIDE.md` | New "Mark C/C++ code" section after "Mark Rust code" (line 98); scan scope (line 161); troubleshooting (line 180) |
| `CHANGELOG.md` | Bullets under `## Unreleased` |
| `src/main/resources/META-INF/plugin.xml` | Description (hosts, C/C++ bullet, framework list) |
| `build.gradle.kts` | `changeNotes` |
| `docs/assurance/software-requirements-specification.md` | New requirements from **QVLX-SRS-034** (current maximum is 033): host gating, marker extraction, scope mapping, malformed/stray reporting, declaration/definition merge |
| `docs/assurance/requirement-test-trace-matrix.csv` | One row per new SRS. Same 10 columns; suggested new test prefix `TST-CPP-0NN`, plus `TST-PLT` for registration |
| `docs/assurance/software-design-description.md` | Inputs/outputs, decomposition, data/control flow, constraints (lexical C/C++, no Nova PSI, spike results) |
| `docs/assurance/interface-control-document.md` | New interfaces from **QVLX-ICD-012** (current maximum is 011): C/C++ marker syntax and the optional header |
| `docs/assurance/tool-scope-and-claims.md` | Move C/C++ from "excluded" (lines 66–80) to the claimed scope, with exact item categories |
| `docs/assurance/known-errors-and-limitations.md` | Update KEL-001 (C/C++ no longer unscanned) and KEL-013 (verified platforms). Add new entries from **KEL-020**: preprocessor not evaluated; macros not expanded; lexical overload naming; header/source merge limits; export macros and other ambiguous declarations; `.h` language ambiguity |
| `BRAND.md` | Subtitle "Requirements Traceability for IntelliJ IDEA", if the user wants it broadened |

Templates and claims must stay advisory: no certification, authority approval,
electronic signature, immutable-record, or target-runtime claims.

---

## 14. Pitfalls

- **Gradle on Java 25 fails.** Use the IntelliJ 2025.2.4 JBR (Java 21).
- **`test --tests X` without `:`** fails in `:annotations` ("No tests found
  for given includes"). Use `:test --tests X`.
- **Nova has no C/C++ PSI.** Do not import `com.jetbrains.cidr.lang.*` or
  `com.jetbrains.rider.cpp.*` into production code. Register by language ID
  string and detect files by extension.
- **Gutter anchoring:** Rust's leaf-at-name approach may not work on Nova
  files (S2). Plan the annotator fallback.
- **Stable-ID collisions:** IDs are `elementType:fullyQualifiedName` with no
  language field. A C function `Function:init` could collide with another
  scanner's entry in a mixed project; Rust names start with the crate, which
  mostly avoids this. Document or prevent it (D6).
- **Export macros** (`MYLIB_API`, `EXPORT`) and attributes before
  declarations break naive lexical parsing.
- **`.h` is ambiguous** (C or C++). Naming must not depend on knowing which.
- **Doxygen** warns on the unknown `@requirements` command (D2).
- **MISRA:** a function-like marker macro (Dir 4.9) and URLs in comments
  (Rule 3.1) may matter to safety-critical users (D1, D3).
- **Version bump:** forgetting to increment `pluginVersion` makes the user's
  build unidentifiable (section 2).
- **Do not commit** `build/`, `rust/target/`, IDE state, absolute paths,
  credentials, or customer evidence. `target/` is already in `.gitignore`.
  Add `cmake-build-*/` if you add a CMake example.

---

## 15. Definition of done

- [ ] Phase 0 spike answers S1–S8 recorded; section 9 decisions confirmed by the user.
- [ ] `qvlx-cpp.xml` loads only in CLion (or the chosen host) and is absent in IntelliJ IDEA and RustRover.
- [ ] C/C++ markers are traced, shown in the gutter, highlighted, inspected with quick fixes, listed in the tool window, navigable, exported, and baselined.
- [ ] Every C/C++ marker is either traced or reported.
- [ ] New parser, rules, quick-fix and fixture tests pass; all existing Java and Rust tests pass unchanged.
- [ ] `verifyPlugin` passes for IntelliJ IDEA, RustRover and CLion.
- [ ] Manual CLion (Nova) smoke checklist (section 12, step 5) passes.
- [ ] README, USER_GUIDE, CHANGELOG, plugin description, change notes and the assurance package are updated (section 13).
- [ ] `pluginVersion` is incremented for each change; work is committed and pushed by the agent, and CI on `main` is green.

---

## 16. Quick reference

| What | Where |
|---|---|
| Extension point | `src/main/kotlin/com/qvlx/requirements/TraceSourceScanner.kt` |
| Shared model and facade | `RequirementsScanner.kt` (`ScanConfig` 19–27, `CodeElementInfo` 29–50, aggregation 69–76, navigation 78–87, class coverage 89–116) |
| Tool window refresh/scan/export | `RequirementsToolWindowContent.kt` (refresh 642–742, `traceArtifact` 931–959, stable ID 1017–1018, baseline context 1047–1062) |
| Trace model | `TraceabilityModel.kt:25-41` |
| Exports | `TraceReportBuilder.kt`; schema `src/main/resources/schemas/requirements-traceability-evidence-v1.json` |
| CI evidence IDs | `CiEvidenceNavigation.kt` |
| Shared inspection messages | `RequirementsAnnotationInspection.kt:179-230` (`RequirementsAnnotationQuickFixLogic`) |
| Frameworks | `ComplianceFrameworks.kt` |
| Rust template | `RustTraceParser.kt`, `RustTraceNaming.kt`, `RustTraceFiles.kt`, `RustRequirementsScanner.kt`, `RustMarkerRules.kt`, `RustMarkerQuickFixes.kt`, `RustRequirementsMarkerInspection.kt`, `RustRequirementsLineMarkerProvider.kt`, `RustRequirementsHighlightingAnnotator.kt`, `META-INF/qvlx-rust.xml` |
| Rust tests | `src/test/kotlin/com/qvlx/requirements/Rust*Test.kt` |
| Build | `build.gradle.kts`, `gradle.properties`, `settings.gradle.kts` |
| CI / release | `.github/workflows/ci.yml`, `.github/workflows/release.yml` |
| Process | `CONTRIBUTING.md`, `docs/assurance/README.md` |
| CLion SDK docs | <https://plugins.jetbrains.com/docs/intellij/clion.html> |
