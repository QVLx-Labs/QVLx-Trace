package com.qvlx.requirements

import com.intellij.codeInsight.daemon.GutterIconNavigationHandler
import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.codeInsight.daemon.LineMarkerProvider
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.util.Computable
import com.intellij.psi.PsiElement
import java.awt.event.MouseEvent

/**
 * Gutter badges for Rust items: coverage (red/yellow/green) plus classification.
 * Shown for marked items and for unmarked public, non-test functions, methods,
 * types (except traits), and `const`/`static` items. Clicking opens QVLx Trace.
 */
class RustRequirementsLineMarkerProvider : LineMarkerProvider {

    override fun getLineMarkerInfo(element: PsiElement): LineMarkerInfo<*>? {
        val (analysis, item) = RustTraceFiles.itemNamedBy(element) ?: return null
        if (!showsMarker(item)) return null
        val project = element.project
        val profile = RequirementsComplianceSettings.getInstance(project).profile()
        val evidence = RustTraceFiles.evidence(project, item.marker)
        val methods = if (item.kind.isType && item.kind != RustTraceParser.ItemKind.TRAIT) {
            analysis.items.filter { candidate ->
                candidate.kind == RustTraceParser.ItemKind.METHOD &&
                    candidate.isPublic && !candidate.isTest &&
                    candidate.modulePath == item.modulePath &&
                    candidate.owner?.kind == RustTraceParser.OwnerKind.IMPL &&
                    candidate.owner?.typeName == item.name
            }.map { RustTraceFiles.evidence(project, it.marker) }
        } else {
            emptyList()
        }
        val coverage = if (methods.isEmpty()) evidence.coverage else aggregateCoverage(methods)
        val criticality = if (methods.isEmpty()) {
            evidence.criticality
        } else {
            RequirementsCoverageCalculator.CriticalityLevel.aggregate(
                (listOf(evidence) + methods).map { it.classification },
                profile
            )
        }
        val tooltip = tooltip(profile, evidence, coverage, criticality, methods)
        return LineMarkerInfo(
            element,
            element.textRange,
            RequirementsCoverageIcon(coverage, criticality),
            { tooltip },
            RustTraceNavigationHandler(),
            GutterIconRenderer.Alignment.LEFT,
            { tooltip }
        )
    }

    companion object {
        fun showsMarker(item: RustTraceParser.Item): Boolean = when {
            item.marker != null -> true
            item.isTest -> false
            item.kind == RustTraceParser.ItemKind.TRAIT -> false
            else -> item.isPublic
        }

        /** Same thresholds as the Java class aggregate: 90% and above full, 25% and above partial. */
        fun aggregateCoverage(methods: List<RustTraceFiles.Evidence>): RequirementsCoverageCalculator.CoverageLevel {
            val average = methods.sumOf { it.coverage.percentage } / methods.size
            return when {
                average >= 90 -> RequirementsCoverageCalculator.CoverageLevel.FULL
                average >= 25 -> RequirementsCoverageCalculator.CoverageLevel.PARTIAL
                else -> RequirementsCoverageCalculator.CoverageLevel.NONE
            }
        }

        private fun tooltip(
            profile: ComplianceFrameworks.Profile,
            evidence: RustTraceFiles.Evidence,
            coverage: RequirementsCoverageCalculator.CoverageLevel,
            criticality: RequirementsCoverageCalculator.CriticalityLevel,
            methods: List<RustTraceFiles.Evidence>
        ): String {
            val separator = "━━━━━━━━━━━━━━━━━━━━━━━━"
            return buildList {
                add(QvlxBrand.PRODUCT)
                add("Framework: ${profile.displayName}")
                add(separator)
                if (methods.isEmpty()) {
                    add("Coverage: ${coverage.percentage}% - ${RequirementsCoverageCalculator.getCoverageDescription(coverage)}")
                } else {
                    add(
                        "Coverage: ${methods.sumOf { it.coverage.percentage } / methods.size}% " +
                            "(Aggregate from ${methods.size} methods in this file)"
                    )
                }
                if (criticality.state == RequirementsCoverageCalculator.ClassificationState.MISSING) {
                    add("Criticality: Unknown/Unspecified")
                } else {
                    add("${profile.classificationName}: ${criticality.label} - ${criticality.description}")
                    if (methods.isNotEmpty()) add("(Highest valid type or contained-method classification)")
                }
                add(separator)
                if (evidence.requirementIds.isNotEmpty()) {
                    add("Requirements: ${evidence.requirementIds.joinToString(", ")}")
                } else if (methods.isEmpty()) {
                    add("Requirements: None (Uncovered)")
                }
                if (evidence.resolvedUrls.isNotEmpty()) add("Jira Links: ${evidence.resolvedUrls.size} ticket(s)")
                if (evidence.description.isNotEmpty()) add("Description: ${evidence.description}")
                if (methods.isNotEmpty()) {
                    val full = methods.count { it.coverage == RequirementsCoverageCalculator.CoverageLevel.FULL }
                    val partial = methods.count { it.coverage == RequirementsCoverageCalculator.CoverageLevel.PARTIAL }
                    add("Methods: $full full (100%), $partial partial (50%), ${methods.size - full - partial} none (0%)")
                }
                add(separator)
                add("Click to open QVLx Trace")
            }.joinToString("\n")
        }
    }
}

/**
 * Resolves the clicked Rust item's qualified name and scan scope at click time,
 * then focuses it in the QVLx Trace tool window.
 */
class RustTraceNavigationHandler : GutterIconNavigationHandler<PsiElement> {
    override fun navigate(e: MouseEvent?, elt: PsiElement?) {
        val element = elt ?: return
        val target = ApplicationManager.getApplication().runReadAction(Computable { navigationTarget(element) })
        target?.navigate(e, element)
    }

    private fun navigationTarget(element: PsiElement): RequirementsTableNavigationHandler? {
        if (!element.isValid) return null
        val (_, item) = RustTraceFiles.itemNamedBy(element) ?: return null
        val project = element.project
        val file = element.containingFile?.virtualFile ?: return null
        val location = RustTraceFiles.CrateLocator(project).locate(file)
        val isTestSource = item.isTest || location.isTestPath
        val fullyQualifiedName = RustRequirementsScanner.scannedIdentity(
            project,
            file,
            item,
            RequirementsScanner.ScanConfig(
                includePrivateMethods = !item.isPublic,
                includeTestClasses = isTestSource,
                includeFields = item.kind.isValue
            )
        ) ?: return null
        return RequirementsTableNavigationHandler(
            project,
            fullyQualifiedName,
            isTestSource = isTestSource,
            isField = item.kind.isValue,
            isPrivate = !item.isPublic,
            isProjectSource = file.isValid && ProjectFileIndex.getInstance(project).isInContent(file)
        )
    }
}
