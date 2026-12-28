package com.qvlx.requirements

import com.intellij.lang.injection.InjectedLanguageManager
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.roots.TestSourcesFilter
import com.intellij.openapi.util.Key
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.CachedValue
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import java.io.IOException

/** Platform glue shared by the Rust scanner, gutter, annotator, and inspection. */
object RustTraceFiles {
    private val ANALYSIS_KEY = Key.create<CachedValue<RustTraceParser.Result>>("com.qvlx.requirements.rustTraceAnalysis")
    private val NOTHING_TRACED = RustTraceParser.parse("")

    /**
     * Parse result for the current PSI text of [file], cached until the file changes. Injected
     * Rust fragments, such as `macro_rules!` bodies and doc-test code, are not traced: the scanner
     * reads only project files, and the host file reports markers written inside a macro.
     */
    fun analysis(file: PsiFile): RustTraceParser.Result =
        if (InjectedLanguageManager.getInstance(file.project).isInjectedFragment(file)) NOTHING_TRACED
        else CachedValuesManager.getCachedValue(file, ANALYSIS_KEY) {
            CachedValueProvider.Result.create(RustTraceParser.parse(file.viewProvider.contents), file)
        }

    /** Returns the item whose name identifier is exactly the leaf [element]. */
    fun itemNamedBy(element: PsiElement): Pair<RustTraceParser.Result, RustTraceParser.Item>? {
        if (element.firstChild != null) return null
        val first = element.node?.chars?.firstOrNull() ?: return null
        if (first != '_' && !Character.isUnicodeIdentifierStart(first)) return null
        val file = element.containingFile ?: return null
        val range = element.textRange ?: return null
        val analysis = analysis(file)
        val item = analysis.itemAtName(range.startOffset) ?: return null
        return if (item.nameEndOffset == range.endOffset) analysis to item else null
    }

    data class Location(
        val modulePath: List<String>,
        val isTestPath: Boolean
    )

    /**
     * Locates source files in their Cargo package. Create one per scan so manifests
     * are read once per directory.
     */
    class CrateLocator(private val project: Project) {
        private val identifiers = HashMap<String, String?>()

        fun locate(file: VirtualFile): Location {
            val fileIndex = ProjectFileIndex.getInstance(project)
            val contentRoot = fileIndex.getContentRootForFile(file)
            var directory = file.parent
            while (directory != null) {
                val crate = crateIdentifier(directory)
                if (crate != null) {
                    val relative = VfsUtilCore.getRelativePath(file, directory, '/') ?: file.name
                    return Location(
                        listOf(crate) + RustTraceNaming.modulePath(relative),
                        RustTraceNaming.isTestPath(relative) || TestSourcesFilter.isTestSources(file, project)
                    )
                }
                if (directory == contentRoot) break
                directory = directory.parent
            }
            val base = contentRoot ?: project.guessProjectDir()
            val relative = base?.let { VfsUtilCore.getRelativePath(file, it, '/') } ?: file.name
            return Location(
                RustTraceNaming.modulePath(relative),
                RustTraceNaming.isTestPath(relative) || TestSourcesFilter.isTestSources(file, project)
            )
        }

        private fun crateIdentifier(directory: VirtualFile): String? {
            val key = directory.path
            if (identifiers.containsKey(key)) return identifiers[key]
            return readCrateIdentifier(directory).also { identifiers[key] = it }
        }

        private fun readCrateIdentifier(directory: VirtualFile): String? {
            val manifest = directory.findChild("Cargo.toml")?.takeIf { !it.isDirectory } ?: return null
            val text = FileDocumentManager.getInstance().getCachedDocument(manifest)?.charsSequence
                ?: try {
                    VfsUtilCore.loadText(manifest)
                } catch (_: IOException) {
                    return null
                }
            return RustTraceNaming.packageName(text)?.let(RustTraceNaming::crateIdentifier)
        }
    }

    /** Resolved trace evidence for one marker, using the project's Jira settings and profile. */
    data class Evidence(
        val requirementIds: List<String>,
        val explicitUrls: List<String>,
        val resolvedUrls: List<String>,
        val classification: String,
        val description: String,
        val coverage: RequirementsCoverageCalculator.CoverageLevel,
        val criticality: RequirementsCoverageCalculator.CriticalityLevel
    )

    fun evidence(project: Project, marker: RustTraceParser.Marker?): Evidence {
        val ids = marker?.requirementIds.orEmpty()
        val explicit = marker?.jiraUrls.orEmpty()
        val resolved = RequirementsLinks.resolve(project, ids, explicit)
        val classification = marker?.classification.orEmpty()
        return Evidence(
            requirementIds = ids,
            explicitUrls = explicit,
            resolvedUrls = resolved,
            classification = classification,
            description = marker?.description.orEmpty(),
            coverage = RequirementsCoverageCalculator.calculateCoverageFromAnnotation(ids, resolved),
            criticality = RequirementsCoverageCalculator.CriticalityLevel.fromString(
                classification,
                RequirementsComplianceSettings.getInstance(project).profile()
            )
        )
    }
}
