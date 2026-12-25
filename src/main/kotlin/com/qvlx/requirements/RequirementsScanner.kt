package com.qvlx.requirements

import com.intellij.openapi.project.Project
import com.intellij.psi.*
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.searches.AllClassesSearch
import com.intellij.openapi.roots.TestSourcesFilter
import com.intellij.psi.SmartPointerManager
import com.intellij.psi.SmartPsiElementPointer
import com.intellij.openapi.vfs.VirtualFile

/**
 * Scans entire codebase to find ALL code elements and their requirement coverage
 * Similar to how SonarQube scans all code for test coverage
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
        val elementPointer: SmartPsiElementPointer<PsiElement>,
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
    fun scanProject(project: Project, config: ScanConfig = ScanConfig()): List<CodeElementInfo> {
        val results = mutableListOf<CodeElementInfo>()
        val scope = GlobalSearchScope.projectScope(project)

        // Find all classes in project
        val allClasses = AllClassesSearch.search(scope, project)

        allClasses.forEach { psiClass ->
            if (!config.includeInnerClasses && psiClass.containingClass != null) {
                return@forEach
            }

            // Skip test classes if configured
            if (!config.includeTestClasses && isTestClass(psiClass)) {
                return@forEach
            }

            // Skip generated or synthetic classes
            if (isGeneratedClass(psiClass)) {
                return@forEach
            }

            // Scan the class itself
            results.add(scanElement(psiClass))

            // Scan all methods in the class
            psiClass.methods.forEach { method ->
                // Skip private methods if configured
                if (!config.includePrivateMethods && method.hasModifierProperty(PsiModifier.PRIVATE)) {
                    return@forEach
                }

                // Skip synthetic/generated methods
                if (isSyntheticMethod(method)) {
                    return@forEach
                }

                results.add(scanElement(method, psiClass.qualifiedName))
            }

            // Scan fields if configured
            if (config.includeFields) {
                psiClass.fields.forEach { field ->
                    if (!config.includePrivateMethods && field.hasModifierProperty(PsiModifier.PRIVATE)) {
                        return@forEach
                    }
                    results.add(scanElement(field, psiClass.qualifiedName))
                }
            }

        }

        return results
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

    /**
     * Scan a single element (method, class, or field)
     */
    private fun scanElement(element: PsiModifierListOwner, parentClassName: String? = null): CodeElementInfo {
        val annotation = RequirementsAnnotationApi.findRequirementsAnnotation(element)

        val hasRequirements = annotation != null
        val requirementIds = if (annotation != null) RequirementsAnnotationValues.stringValues(annotation, "value") else emptyList()
        val explicitJiraUrls = if (annotation != null) RequirementsAnnotationValues.stringValues(annotation, "jiraUrls") else emptyList()
        val jiraUrls = RequirementsLinks.resolve(element.project, requirementIds, explicitJiraUrls)
        val requirementLinks = resolveRequirementLinks(element.project, requirementIds, explicitJiraUrls)
        val level = if (annotation != null) RequirementsAnnotationValues.classification(annotation) else ""
        val description = if (annotation != null) getAnnotationValue(annotation, "description") else ""

        val coverage = RequirementsCoverageCalculator.calculateCoverageFromAnnotation(requirementIds, jiraUrls)
        val profile = RequirementsComplianceSettings.getInstance(element.project).profile()
        val criticality = RequirementsCoverageCalculator.CriticalityLevel.fromString(level, profile)

        val elementName = when (element) {
            is PsiMethod -> "${element.containingClass?.name}.${element.name}()"
            is PsiClass -> element.name ?: "Unknown"
            is PsiField -> "${element.containingClass?.name}.${element.name}"
            else -> element.toString()
        }

        val fullyQualifiedName = when (element) {
            is PsiMethod -> {
                val signature = element.parameterList.parameters.joinToString(",", "(", ")") {
                    it.type.canonicalText
                }
                "${element.containingClass?.qualifiedName}.${element.name}$signature"
            }
            is PsiClass -> element.qualifiedName ?: element.name ?: "Unknown"
            is PsiField -> "${element.containingClass?.qualifiedName}.${element.name}"
            else -> element.toString()
        }

        val elementType = when (element) {
            is PsiMethod -> "Method"
            is PsiClass -> "Class"
            is PsiField -> "Field"
            else -> "Unknown"
        }

        return CodeElementInfo(
            psiElement = element as PsiElement,
            elementPointer = SmartPointerManager.createPointer(element),
            virtualFile = element.containingFile?.virtualFile,
            startOffset = element.textRange.startOffset,
            endOffset = element.textRange.endOffset,
            elementName = elementName,
            elementType = elementType,
            fullyQualifiedName = fullyQualifiedName,
            hasRequirements = hasRequirements,
            requirementIds = requirementIds,
            jiraUrls = jiraUrls,
            requirementLinks = requirementLinks,
            level = level,
            description = description,
            coverage = coverage,
            criticality = criticality,
            parentClassName = parentClassName
        )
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

    private fun isTestClass(psiClass: PsiClass): Boolean {
        val virtualFile = psiClass.containingFile?.virtualFile ?: return false
        return TestSourcesFilter.isTestSources(virtualFile, psiClass.project)
    }

    private fun isGeneratedClass(psiClass: PsiClass): Boolean {
        // Check for @Generated annotation or "Generated" in class name
        return psiClass.name?.contains("Generated") == true ||
            psiClass.annotations.any { it.qualifiedName?.contains("Generated") == true }
    }

    private fun isSyntheticMethod(method: PsiMethod): Boolean {
        // Skip synthetic methods (like enum values(), valueOf(), etc.)
        return method.name in listOf("values", "valueOf") ||
            method.name.startsWith("access$") ||
            method.name.contains("$")
    }

    private fun getAnnotationValue(annotation: PsiAnnotation, attributeName: String): String {
        return RequirementsAnnotationValues.stringValue(annotation, attributeName)
    }
}
