package com.qvlx.requirements

import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.editor.markup.TextAttributes
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import javax.swing.Icon

/**
 * Adds C/C++ name highlighting and range-based gutter badges. The arbitrary
 * name range avoids depending on Nova token-level PSI leaves.
 */
class CppRequirementsHighlightingAnnotator : Annotator {
    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        if (!CppTraceFiles.isSupportedHost()) return
        val file = element as? PsiFile ?: return
        val analysis = CppTraceFiles.analysis(file)
        analysis.items
            .filter(::showsMarker)
            .forEach { item ->
                val range = TextRange(item.nameOffset, item.nameEndOffset)
                val evidence = CppTraceFiles.evidence(file.project, item.marker)
                val presentation = presentation(file, item, analysis, evidence)
                val builder = holder.newSilentAnnotation(HighlightSeverity.INFORMATION)
                    .range(range)
                    .gutterIconRenderer(
                        CppGutterIcon(
                            file,
                            item,
                            presentation.coverage,
                            presentation.criticality,
                            presentation.tooltip
                        )
                    )
                if (item.marker != null) {
                    builder.enforcedTextAttributes(
                        TextAttributes().apply {
                            backgroundColor = RequirementsHighlightStyle.REQUIREMENTS_BACKGROUND
                        }
                    )
                }
                builder.tooltip(presentation.tooltip).create()
            }
    }

    companion object {
        fun showsMarker(item: CppTraceParser.Item): Boolean =
            item.marker != null || (item.isPublic && !item.isTest)

        private fun presentation(
            file: PsiFile,
            item: CppTraceParser.Item,
            analysis: CppTraceParser.Result,
            evidence: CppTraceFiles.Evidence
        ): Presentation {
            val project = file.project
            val profile = RequirementsComplianceSettings.getInstance(project).profile()
            val methods = if (item.kind.isType) {
                analysis.items.filter {
                    it.kind == CppTraceParser.ItemKind.METHOD &&
                        it.isPublic &&
                        !it.isTest &&
                        it.ownerType == item.name
                }.map { CppTraceFiles.evidence(project, it.marker) }
            } else {
                emptyList()
            }
            val coverage = if (methods.isEmpty()) {
                evidence.coverage
            } else {
                val average = methods.sumOf { it.coverage.percentage } / methods.size
                when {
                    average >= 90 -> RequirementsCoverageCalculator.CoverageLevel.FULL
                    average >= 25 -> RequirementsCoverageCalculator.CoverageLevel.PARTIAL
                    else -> RequirementsCoverageCalculator.CoverageLevel.NONE
                }
            }
            val criticality = if (methods.isEmpty()) {
                evidence.criticality
            } else {
                RequirementsCoverageCalculator.CriticalityLevel.aggregate(
                    (listOf(evidence) + methods).map { it.classification },
                    profile
                )
            }
            val tooltip = buildList {
                add(QvlxBrand.PRODUCT)
                add("Framework: ${profile.displayName}")
                add("━━━━━━━━━━━━━━━━━━━━━━━━")
                add("Coverage: ${coverage.percentage}% - ${RequirementsCoverageCalculator.getCoverageDescription(coverage)}")
                if (criticality.state == RequirementsCoverageCalculator.ClassificationState.MISSING) {
                    add("Criticality: Unknown/Unspecified")
                } else {
                    add("${profile.classificationName}: ${criticality.label} - ${criticality.description}")
                }
                add("━━━━━━━━━━━━━━━━━━━━━━━━")
                if (evidence.requirementIds.isNotEmpty()) {
                    add("Requirements: ${evidence.requirementIds.joinToString(", ")}")
                } else if (methods.isEmpty()) {
                    add("Requirements: None (Uncovered)")
                }
                if (evidence.resolvedUrls.isNotEmpty()) {
                    add("Jira Links: ${evidence.resolvedUrls.size} ticket(s)")
                }
                if (evidence.description.isNotEmpty()) add("Description: ${evidence.description}")
                if (methods.isNotEmpty()) add("Methods: ${methods.size} aggregated in this file")
                add("━━━━━━━━━━━━━━━━━━━━━━━━")
                add("Click to open QVLx Trace")
            }.joinToString("\n")
            return Presentation(coverage, criticality, tooltip)
        }
    }

    private data class Presentation(
        val coverage: RequirementsCoverageCalculator.CoverageLevel,
        val criticality: RequirementsCoverageCalculator.CriticalityLevel,
        val tooltip: String
    )

    private class CppGutterIcon(
        private val file: PsiFile,
        private val item: CppTraceParser.Item,
        private val coverage: RequirementsCoverageCalculator.CoverageLevel,
        private val criticality: RequirementsCoverageCalculator.CriticalityLevel,
        private val tooltip: String
    ) : GutterIconRenderer() {
        override fun getIcon(): Icon = RequirementsCoverageIcon(coverage, criticality)

        override fun getTooltipText(): String = tooltip

        override fun getAlignment(): Alignment = Alignment.LEFT

        override fun getClickAction(): AnAction = object : AnAction() {
            override fun actionPerformed(e: AnActionEvent) {
                navigate()
            }
        }

        private fun navigate() {
            val virtualFile = file.virtualFile ?: return
            val location = CppTraceFiles.location(file.project, virtualFile)
            val isTestSource = item.isTest || CppTraceNaming.isTestPath(
                location.relativePath,
                virtualFile.name
            )
            val fullyQualifiedName = CppRequirementsScanner.scannedIdentity(
                file.project,
                virtualFile,
                item,
                RequirementsScanner.ScanConfig(
                    includePrivateMethods = !item.isPublic,
                    includeTestClasses = isTestSource,
                    includeFields = item.kind.isValue
                )
            ) ?: return
            val target = RequirementsTableNavigationHandler(
                file.project,
                fullyQualifiedName,
                isTestSource = isTestSource,
                isField = item.kind.isValue,
                isPrivate = !item.isPublic,
                isProjectSource = ProjectFileIndex.getInstance(file.project).isInContent(virtualFile)
            )
            target.navigate(null, file)
        }

        override fun equals(other: Any?): Boolean =
            other is CppGutterIcon && other.file == file && other.item == item

        override fun hashCode(): Int = 31 * file.hashCode() + item.hashCode()
    }
}
