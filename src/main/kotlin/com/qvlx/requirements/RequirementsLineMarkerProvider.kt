package com.qvlx.requirements

import com.intellij.codeInsight.daemon.LineMarkerInfo
import com.intellij.codeInsight.daemon.LineMarkerProvider
import com.intellij.openapi.editor.markup.GutterIconRenderer
import com.intellij.openapi.roots.ProjectFileIndex
import com.intellij.openapi.roots.TestSourcesFilter
import com.intellij.psi.*

/**
 * Provides gutter icons for elements annotated with @Requirements
 * Icons show both coverage level (red/yellow/green) and criticality (A/B/C/D/E)
 * Clicking the icon opens the QVLx Trace tool window
 */
class RequirementsLineMarkerProvider : LineMarkerProvider {

    override fun getLineMarkerInfo(element: PsiElement): LineMarkerInfo<*>? {
        // Only look at Java name identifiers for methods, classes, and fields
        if (element !is PsiIdentifier) {
            return null
        }

        // Check if parent is an annotatable element
        val parent = element.parent
        if (parent !is PsiModifierListOwner) {
            return null
        }

        // Only process method names, class names, and field names
        val shouldProcess = when (parent) {
            is PsiMethod -> element == parent.nameIdentifier
            is PsiClass -> element == parent.nameIdentifier && !parent.isInterface && !parent.isAnnotationType
            is PsiField -> element == parent.nameIdentifier
            else -> false
        }

        if (!shouldProcess) {
            return null
        }

        // Skip private/synthetic methods for classes to reduce clutter
        if (parent is PsiMethod) {
            if (parent.hasModifierProperty(PsiModifier.PRIVATE)) {
                return null
            }
            // Skip constructors
            if (parent.isConstructor) {
                return null
            }
        }

        // Get annotation details (may be null for uncovered elements)
        val annotation = RequirementsAnnotationApi.findRequirementsAnnotation(parent)

        val requirementIds: List<String>
        val jiraUrls: List<String>
        val description: String
        val levelString: String

        if (annotation != null) {
            requirementIds = RequirementsAnnotationValues.stringValues(annotation, "value")
            jiraUrls = RequirementsAnnotationValues.stringValues(annotation, "jiraUrls")
            description = RequirementsAnnotationValues.stringValue(annotation, "description")
            levelString = RequirementsAnnotationValues.classification(annotation)
        } else {
            // No annotation - treat as uncovered
            requirementIds = emptyList()
            jiraUrls = emptyList()
            description = ""
            levelString = ""
        }
        val resolvedJiraUrls = RequirementsLinks.resolve(element.project, requirementIds, jiraUrls)

        // Calculate coverage and criticality
        // For classes, aggregate from all methods; for methods, calculate directly
        val coverageLevel = if (parent is PsiClass) {
            calculateClassCoverage(parent)
        } else {
            RequirementsCoverageCalculator.calculateCoverageFromAnnotation(
                requirementIds, resolvedJiraUrls
            )
        }

        // For classes, aggregate criticality from methods
        val criticalityLevel = if (parent is PsiClass) {
            calculateClassCriticality(parent)
        } else {
            RequirementsCoverageCalculator.CriticalityLevel.fromString(
                levelString, RequirementsComplianceSettings.getInstance(element.project).profile()
            )
        }

        // Create composite icon
        val icon = RequirementsCoverageIcon(coverageLevel, criticalityLevel)

        val tooltipText = buildTooltip(requirementIds, resolvedJiraUrls, description, criticalityLevel, coverageLevel, parent)

        val elementName = when (parent) {
            is PsiMethod -> {
                val signature = parent.parameterList.parameters.joinToString(",", "(", ")") {
                    it.type.canonicalText
                }
                "${parent.containingClass?.let(JavaTraceNaming::className)}.${parent.name}$signature"
            }
            is PsiClass -> JavaTraceNaming.className(parent)
            is PsiField -> "${parent.containingClass?.let(JavaTraceNaming::className)}.${parent.name}"
            else -> "Unknown"
        }

        // Get project for navigation
        val project = element.project
        val isTestSource = parent.containingFile?.virtualFile?.let {
            TestSourcesFilter.isTestSources(it, project)
        } == true
        val isProjectSource = parent.containingFile?.virtualFile?.let {
            it.isValid && ProjectFileIndex.getInstance(project).isInContent(it)
        } == true

        return LineMarkerInfo(
            element,
            element.textRange,
            icon,
            { tooltipText },
            RequirementsTableNavigationHandler(
                project,
                elementName,
                isTestSource,
                parent is PsiField,
                parent.hasModifierProperty(PsiModifier.PRIVATE),
                isProjectSource
            ),
            GutterIconRenderer.Alignment.LEFT,
            { tooltipText }
        )
    }

    /**
     * Calculate class coverage by averaging all method coverage percentages
     * 0% = no requirements, 50% = requirements but no Jira, 100% = full traceability
     */
    private fun calculateClassCoverage(psiClass: PsiClass): RequirementsCoverageCalculator.CoverageLevel {
        val publicMethods = psiClass.methods.filter {
            !it.isConstructor && !it.hasModifierProperty(PsiModifier.PRIVATE)
        }

        if (publicMethods.isEmpty()) {
            return RequirementsCoverageCalculator.CoverageLevel.NONE
        }

        // Calculate weighted average of method coverage
        var totalCoveragePercentage = 0
        publicMethods.forEach { method ->
            val annotation = RequirementsAnnotationApi.findRequirementsAnnotation(method)

            val methodCoverage = if (annotation != null) {
                val requirementIds = RequirementsAnnotationValues.stringValues(annotation, "value")
                val jiraUrls = RequirementsLinks.resolve(
                    psiClass.project, requirementIds, RequirementsAnnotationValues.stringValues(annotation, "jiraUrls")
                )
                RequirementsCoverageCalculator.calculateCoverageFromAnnotation(requirementIds, jiraUrls)
            } else {
                RequirementsCoverageCalculator.CoverageLevel.NONE
            }

            totalCoveragePercentage += methodCoverage.percentage
        }

        val averagePercentage = totalCoveragePercentage / publicMethods.size

        // Map average percentage to coverage level
        return when {
            averagePercentage >= 90 -> RequirementsCoverageCalculator.CoverageLevel.FULL
            averagePercentage >= 25 -> RequirementsCoverageCalculator.CoverageLevel.PARTIAL
            else -> RequirementsCoverageCalculator.CoverageLevel.NONE
        }
    }

    /**
     * Calculate class criticality by aggregating from methods
     * Uses highest (most critical) level from any method in the class
     */
    private fun calculateClassCriticality(psiClass: PsiClass): RequirementsCoverageCalculator.CriticalityLevel {
        val profile = RequirementsComplianceSettings.getInstance(psiClass.project).profile()

        val candidates = buildList {
            RequirementsAnnotationApi.findRequirementsAnnotation(psiClass)?.let(::add)
            psiClass.methods.filterNot {
                it.isConstructor || it.hasModifierProperty(PsiModifier.PRIVATE)
            }.forEach { method ->
                RequirementsAnnotationApi.findRequirementsAnnotation(method)?.let(::add)
            }
        }

        return RequirementsCoverageCalculator.CriticalityLevel.aggregate(
            candidates.map(RequirementsAnnotationValues::classification),
            profile
        )
    }

    private fun buildTooltip(
        requirementIds: List<String>,
        jiraUrls: List<String>,
        description: String,
        criticality: RequirementsCoverageCalculator.CriticalityLevel,
        coverage: RequirementsCoverageCalculator.CoverageLevel,
        element: PsiModifierListOwner
    ): String {
        val parts = mutableListOf<String>()
        val profile = RequirementsComplianceSettings.getInstance(element.project).profile()
        parts.add(QvlxBrand.PRODUCT)
        parts.add("Framework: ${profile.displayName}")
        parts.add("━━━━━━━━━━━━━━━━━━━━━━━━")

        // Coverage info - show exact percentage for classes
        if (element is PsiClass) {
            val publicMethods = element.methods.filter {
                !it.isConstructor && !it.hasModifierProperty(PsiModifier.PRIVATE)
            }

            var totalCoveragePercentage = 0
            publicMethods.forEach { method ->
                val annotation = RequirementsAnnotationApi.findRequirementsAnnotation(method)
                val methodCoverage = if (annotation != null) {
                    val reqIds = RequirementsAnnotationValues.stringValues(annotation, "value")
                    val jiraLinks = RequirementsLinks.resolve(
                        element.project, reqIds, RequirementsAnnotationValues.stringValues(annotation, "jiraUrls")
                    )
                    RequirementsCoverageCalculator.calculateCoverageFromAnnotation(reqIds, jiraLinks)
                } else {
                    RequirementsCoverageCalculator.CoverageLevel.NONE
                }
                totalCoveragePercentage += methodCoverage.percentage
            }

            val exactPercentage = if (publicMethods.isNotEmpty()) {
                totalCoveragePercentage / publicMethods.size
            } else 0

            parts.add("Coverage: ${exactPercentage}% (Aggregate from ${publicMethods.size} methods)")
        } else {
            parts.add("Coverage: ${coverage.percentage}% - ${RequirementsCoverageCalculator.getCoverageDescription(coverage)}")
        }

        // Criticality info
        if (criticality.state == RequirementsCoverageCalculator.ClassificationState.MISSING) {
            parts.add("Criticality: Unknown/Unspecified")
        } else {
            parts.add("${profile.classificationName}: ${criticality.label} - ${criticality.description}")
            if (element is PsiClass) {
                parts.add("(Highest valid class or contained-method classification)")
            }
        }

        parts.add("━━━━━━━━━━━━━━━━━━━━━━━━")

        if (requirementIds.isNotEmpty()) {
            parts.add("Requirements: ${requirementIds.joinToString(", ")}")
        } else if (element !is PsiClass) {
            parts.add("Requirements: None (Uncovered)")
        }

        if (jiraUrls.isNotEmpty()) {
            parts.add("Jira Links: ${jiraUrls.size} ticket(s)")
        }

        if (description.isNotEmpty()) {
            parts.add("Description: $description")
        }

        // Method breakdown for classes
        if (element is PsiClass) {
            val publicMethods = element.methods.filter {
                !it.isConstructor && !it.hasModifierProperty(PsiModifier.PRIVATE)
            }
            val fullCoverage = publicMethods.count { method ->
                val annotation = RequirementsAnnotationApi.findRequirementsAnnotation(method)
                if (annotation != null) {
                    val reqIds = RequirementsAnnotationValues.stringValues(annotation, "value")
                    val jiraLinks = RequirementsLinks.resolve(
                        element.project, reqIds, RequirementsAnnotationValues.stringValues(annotation, "jiraUrls")
                    )
                    jiraLinks.isNotEmpty()
                } else false
            }
            val partialCoverage = publicMethods.count { method ->
                val annotation = RequirementsAnnotationApi.findRequirementsAnnotation(method)
                if (annotation != null) {
                    val reqIds = RequirementsAnnotationValues.stringValues(annotation, "value")
                    val jiraLinks = RequirementsLinks.resolve(
                        element.project, reqIds, RequirementsAnnotationValues.stringValues(annotation, "jiraUrls")
                    )
                    reqIds.isNotEmpty() && jiraLinks.isEmpty()
                } else false
            }
            val noCoverage = publicMethods.size - fullCoverage - partialCoverage

            parts.add("Methods: ${fullCoverage} full (100%), ${partialCoverage} partial (50%), ${noCoverage} none (0%)")
        }

        parts.add("━━━━━━━━━━━━━━━━━━━━━━━━")
        parts.add("Click to open QVLx Trace")

        return parts.joinToString("\n")
    }

}
