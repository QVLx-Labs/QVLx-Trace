package com.qvlx.requirements

import com.intellij.lang.injection.InjectedLanguageManager
import com.intellij.openapi.application.ApplicationInfo
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.guessProjectDir
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.roots.TestSourcesFilter
import com.intellij.openapi.util.Key
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.util.CachedValue
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager

/** Platform glue shared by C/C++ scanning, gutter, highlighting, and inspection. */
object CppTraceFiles {
    private val ANALYSIS_KEY =
        Key.create<CachedValue<CppTraceParser.Result>>("com.qvlx.requirements.cppTraceAnalysis")
    private val NOTHING_TRACED = CppTraceParser.parse("")

    val SOURCE_EXTENSIONS = setOf(
        "c", "cp", "cpp", "cc", "cxx", "c++", "cu", "usf", "i", "ii", "m", "mm",
        "ixx", "cppm", "mxx", "cxxm", "c++m", "ccm",
        "h", "hp", "hpp", "hh", "hxx", "h++", "icc", "ino", "tcc", "pch",
        "inc", "inl", "cuh", "tpp", "ipp", "mpp", "ush"
    )

    fun isSupportedHost(): Boolean {
        val build = ApplicationInfo.getInstance().build
        return build.productCode != "CL" || build.baselineVersion >= 253
    }

    fun analysis(file: PsiFile): CppTraceParser.Result =
        if (InjectedLanguageManager.getInstance(file.project).isInjectedFragment(file) ||
            file.virtualFile?.let(::isGeneratedBuildFile) == true
        ) {
            NOTHING_TRACED
        } else {
            CachedValuesManager.getCachedValue(file, ANALYSIS_KEY) {
                val mode = if (file.virtualFile?.extension?.lowercase() in setOf("c", "i", "m")) {
                    CppTraceParser.LanguageMode.C
                } else {
                    CppTraceParser.LanguageMode.CPP
                }
                CachedValueProvider.Result.create(
                    CppTraceParser.parse(file.viewProvider.contents, mode),
                    file
                )
            }
        }

    fun itemNamedBy(element: PsiElement): Pair<CppTraceParser.Result, CppTraceParser.Item>? {
        if (element.firstChild != null) return null
        val file = element.containingFile ?: return null
        val range = element.textRange ?: return null
        val analysis = analysis(file)
        val item = analysis.itemAtName(range.startOffset) ?: return null
        return if (item.nameEndOffset == range.endOffset) analysis to item else null
    }

    data class Location(
        val relativePath: String,
        val isTestPath: Boolean
    )

    fun location(project: Project, file: VirtualFile): Location {
        val index = ProjectFileIndex.getInstance(project)
        val root = index.getContentRootForFile(file) ?: project.guessProjectDir()
        val relative = root?.let { VfsUtilCore.getRelativePath(file, it, '/') } ?: file.path
        return Location(
            relative.replace('\\', '/'),
            CppTraceNaming.isTestPath(relative, file.name) ||
                TestSourcesFilter.isTestSources(file, project)
        )
    }

    /**
     * Declaration keys marked in more than one file occurrence. This is used
     * only by the inspection so a merged scan still exposes duplicate evidence.
     */
    fun duplicateMarkedIdentities(project: Project): Set<String> {
        val manager = PsiManager.getInstance(project)
        val counts = mutableMapOf<String, Int>()
        SOURCE_EXTENSIONS.forEach { extension ->
            FilenameIndex.getAllFilesByExt(
                project,
                extension,
                GlobalSearchScope.projectScope(project)
            ).forEach { file ->
                if (isGeneratedBuildFile(file)) return@forEach
                val psiFile = manager.findFile(file) ?: return@forEach
                analysis(psiFile).items.forEach { item ->
                    if (item.marker != null) {
                        val identity = markerIdentity(file, item)
                        counts[identity] = counts.getOrDefault(identity, 0) + 1
                    }
                }
            }
        }
        return counts.filterValues { it > 1 }.keys
    }

    fun markerIdentity(file: VirtualFile, item: CppTraceParser.Item): String =
        item.kind.elementType +
            "\u0000" + item.declarationKey +
            "\u0000" + item.conditions.joinToString("\u0000") +
            "\u0000" + if (item.isFileLocal) file.path else ""

    fun isGeneratedBuildFile(file: VirtualFile): Boolean {
        val path = file.path.replace('\\', '/').lowercase()
        return path.substringBeforeLast('/').split('/').any {
            it.startsWith("cmake-build-") ||
                it in setOf("build", "out", ".build", "_build", "bazel-bin", "bazel-out")
        }
    }

    data class Evidence(
        val requirementIds: List<String>,
        val explicitUrls: List<String>,
        val resolvedUrls: List<String>,
        val classification: String,
        val description: String,
        val coverage: RequirementsCoverageCalculator.CoverageLevel,
        val criticality: RequirementsCoverageCalculator.CriticalityLevel
    )

    fun evidence(project: Project, marker: CppTraceParser.Marker?): Evidence {
        val ids = marker?.requirementIds.orEmpty()
        val explicit = marker?.jiraUrls.orEmpty()
        val resolved = RequirementsLinks.resolve(project, ids, explicit)
        val classification = marker?.classification.orEmpty()
        return Evidence(
            ids,
            explicit,
            resolved,
            classification,
            marker?.description.orEmpty(),
            RequirementsCoverageCalculator.calculateCoverageFromAnnotation(ids, resolved),
            RequirementsCoverageCalculator.CriticalityLevel.fromString(
                classification,
                RequirementsComplianceSettings.getInstance(project).profile()
            )
        )
    }
}
