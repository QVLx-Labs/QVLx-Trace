package com.qvlx.requirements

import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.SmartPsiElementPointer
import com.intellij.psi.SmartPsiFileRange
import com.intellij.openapi.vfs.VirtualFile

/**
 * Scans entire codebase to find ALL code elements and their requirement coverage
 * Similar to how SonarQube scans all code for test coverage
 *
 * Language-specific discovery is delegated to [TraceSourceScanner] extensions,
 * which are registered only when the matching language support is installed.
 */
object RequirementsScanner {

    /**
     * Scan configuration - what to include/exclude
     */
    data class ScanConfig(
        val includePrivateMethods: Boolean = false,
        val includeTestClasses: Boolean = false,
        val includeFields: Boolean = false,
        val includeInnerClasses: Boolean = true
    )

    /**
     * Result of scanning a single code element
     */
    data class CodeElementInfo(
        val psiElement: PsiElement,
        val elementPointer: SmartPsiElementPointer<out PsiElement>,
        val virtualFile: VirtualFile?,
        val startOffset: Int,
        val endOffset: Int,
        val elementName: String,
        val elementType: String,
        val fullyQualifiedName: String,
        val hasRequirements: Boolean,
        val requirementIds: List<String>,
        val jiraUrls: List<String>,
        val requirementLinks: Map<String, List<String>> = emptyMap(),
        val level: String,
        val description: String,
        val coverage: RequirementsCoverageCalculator.CoverageLevel,
        val criticality: RequirementsCoverageCalculator.CriticalityLevel,
        val parentClassName: String? = null
    )

    /**
     * Class-level coverage information
     */
    data class ClassCoverageInfo(
        val className: String,
        val totalMethods: Int,
        val coveredMethods: Int,
        val coveragePercentage: Double
    ) {
        val isFullyCovered: Boolean get() = coveragePercentage >= 100.0
        val isPartiallyCovered: Boolean get() = coveragePercentage > 0.0 && coveragePercentage < 100.0
        val isUncovered: Boolean get() = coveragePercentage == 0.0
    }

    /**
     * Scan entire project for all code elements and their coverage
     */
    fun scanProject(project: Project, config: ScanConfig = ScanConfig()): List<CodeElementInfo> =
        TraceSourceScanner.EP_NAME.extensionList.flatMap { it.scan(project, config) }

    /**
     * Returns whether a file-system change at [path] can affect any registered scanner.
     */
    fun isRelevantSourcePath(path: String): Boolean =
        TraceSourceScanner.EP_NAME.extensionList.any { it.isRelevantPath(path) }

    /**
     * Current source range of [entry] for navigation, or null when its element is gone.
     * Element pointers (Java) use the whole element; file-range pointers (Rust) use the
     * tracked item range, because their element is the containing file.
     */
    fun liveNavigationRange(entry: CodeElementInfo): TextRange? {
        val pointer = entry.elementPointer
        val element = pointer.element?.takeIf { it.isValid } ?: return null
        return if (pointer is SmartPsiFileRange) pointer.range?.let(TextRange::create) else element.textRange
    }

    /**
     * Calculate class-level coverage statistics
     */
    fun calculateClassCoverage(elements: List<CodeElementInfo>): Map<String, ClassCoverageInfo> {
        val classCoverage = mutableMapOf<String, ClassCoverageInfo>()

        // Group methods by class
        val methodsByClass = elements
            .filter { it.elementType == "Method" && it.parentClassName != null }
            .groupBy { it.parentClassName!! }

        methodsByClass.forEach { (className, methods) ->
            val total = methods.size
            val covered = methods.count {
                it.coverage != RequirementsCoverageCalculator.CoverageLevel.NONE
            }
            val percentage = if (total > 0) (covered * 100.0 / total) else 0.0

            classCoverage[className] = ClassCoverageInfo(
                className,
                total,
                covered,
                percentage
            )
        }

        return classCoverage
    }

    fun resolveRequirementLinks(
        project: Project,
        requirementIds: List<String>,
        explicitJiraUrls: List<String>
    ): Map<String, List<String>> {
        val normalizedIds = requirementIds.map(String::trim).filter(String::isNotEmpty).distinct()
        return normalizedIds.associateWith { requirementId ->
            buildList {
                RequirementsLinks.resolve(project, listOf(requirementId), emptyList()).forEach(::add)
                val index = normalizedIds.indexOf(requirementId)
                if (explicitJiraUrls.size == normalizedIds.size &&
                    index in explicitJiraUrls.indices
                ) {
                    add(explicitJiraUrls[index])
                } else if (explicitJiraUrls.size == 1 && normalizedIds.size == 1) {
                    add(explicitJiraUrls.first())
                } else {
                    explicitJiraUrls.filter { url ->
                        url.substringBefore('?').substringAfterLast('/').equals(
                            requirementId,
                            ignoreCase = true
                        )
                    }.forEach(::add)
                }
            }.filter(RequirementsLinks::isValidJiraUrl).distinct()
        }
    }
}
