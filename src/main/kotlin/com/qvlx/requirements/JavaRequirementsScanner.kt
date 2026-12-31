package com.qvlx.requirements

import com.intellij.openapi.project.Project
import com.intellij.openapi.roots.GeneratedSourcesFilter
import com.intellij.openapi.roots.TestSourcesFilter
import com.intellij.psi.PsiAnnotation
import com.intellij.psi.PsiClass
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiField
import com.intellij.psi.PsiMethod
import com.intellij.psi.PsiModifier
import com.intellij.psi.PsiModifierListOwner
import com.intellij.psi.SmartPointerManager
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.searches.AllClassesSearch

/**
 * Scans Java classes, methods, and optional fields for `@Requirements` annotations.
 * Registered only when the IDE provides Java support.
 */
class JavaRequirementsScanner : TraceSourceScanner {

    override fun isRelevantPath(path: String): Boolean = path.endsWith(".java", ignoreCase = true)

    override fun scan(
        project: Project,
        config: RequirementsScanner.ScanConfig
    ): List<RequirementsScanner.CodeElementInfo> {
        val results = mutableListOf<RequirementsScanner.CodeElementInfo>()
        val scope = GlobalSearchScope.projectScope(project)

        AllClassesSearch.search(scope, project).forEach { psiClass ->
            if (!config.includeInnerClasses && psiClass.containingClass != null) {
                return@forEach
            }

            if (!config.includeTestClasses && isTestClass(psiClass)) {
                return@forEach
            }

            if (isGeneratedClass(psiClass)) {
                return@forEach
            }

            results.add(scanElement(psiClass))
            scanMembers(psiClass, config, results)
            JavaTraceNaming.anonymousClassesOf(psiClass).forEach { scanMembers(it, config, results) }
        }

        return results
    }

    /** Methods and optional fields of [psiClass]; anonymous classes contribute members only. */
    private fun scanMembers(
        psiClass: PsiClass,
        config: RequirementsScanner.ScanConfig,
        results: MutableList<RequirementsScanner.CodeElementInfo>
    ) {
        val className = JavaTraceNaming.className(psiClass)
        psiClass.methods.forEach { method ->
            if (!config.includePrivateMethods && method.hasModifierProperty(PsiModifier.PRIVATE)) {
                return@forEach
            }

            if (isSyntheticMethod(method)) {
                return@forEach
            }

            results.add(scanElement(method, className))
        }

        if (config.includeFields) {
            psiClass.fields.forEach { field ->
                if (!config.includePrivateMethods && field.hasModifierProperty(PsiModifier.PRIVATE)) {
                    return@forEach
                }
                results.add(scanElement(field, className))
            }
        }
    }

    private fun scanElement(
        element: PsiModifierListOwner,
        parentClassName: String? = null
    ): RequirementsScanner.CodeElementInfo {
        val annotation = RequirementsAnnotationApi.findRequirementsAnnotation(element)

        val hasRequirements = annotation != null
        val requirementIds = if (annotation != null) RequirementsAnnotationValues.stringValues(annotation, "value") else emptyList()
        val explicitJiraUrls = if (annotation != null) RequirementsAnnotationValues.stringValues(annotation, "jiraUrls") else emptyList()
        val jiraUrls = RequirementsLinks.resolve(element.project, requirementIds, explicitJiraUrls)
        val requirementLinks = RequirementsScanner.resolveRequirementLinks(element.project, requirementIds, explicitJiraUrls)
        val level = if (annotation != null) RequirementsAnnotationValues.classification(annotation) else ""
        val description = if (annotation != null) getAnnotationValue(annotation, "description") else ""

        val coverage = RequirementsCoverageCalculator.calculateCoverageFromAnnotation(requirementIds, jiraUrls)
        val profile = RequirementsComplianceSettings.getInstance(element.project).profile()
        val criticality = RequirementsCoverageCalculator.CriticalityLevel.fromString(level, profile)

        val elementName = when (element) {
            is PsiMethod -> "${element.containingClass?.let(JavaTraceNaming::simpleClassName)}.${element.name}()"
            is PsiClass -> element.name ?: "Unknown"
            is PsiField -> "${element.containingClass?.let(JavaTraceNaming::simpleClassName)}.${element.name}"
            else -> element.toString()
        }

        val fullyQualifiedName = when (element) {
            is PsiMethod -> {
                val signature = element.parameterList.parameters.joinToString(",", "(", ")") {
                    it.type.canonicalText
                }
                "${element.containingClass?.let(JavaTraceNaming::className)}.${element.name}$signature"
            }
            is PsiClass -> JavaTraceNaming.className(element)
            is PsiField -> "${element.containingClass?.let(JavaTraceNaming::className)}.${element.name}"
            else -> element.toString()
        }

        val elementType = when (element) {
            is PsiMethod -> "Method"
            is PsiClass -> "Class"
            is PsiField -> "Field"
            else -> "Unknown"
        }

        return RequirementsScanner.CodeElementInfo(
            psiElement = element as PsiElement,
            elementPointer = SmartPointerManager.createPointer(element as PsiElement),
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

    private fun isTestClass(psiClass: PsiClass): Boolean {
        val virtualFile = psiClass.containingFile?.virtualFile ?: return false
        return TestSourcesFilter.isTestSources(virtualFile, psiClass.project)
    }

    private fun isGeneratedClass(psiClass: PsiClass): Boolean {
        val file = psiClass.containingFile?.virtualFile
        return !psiClass.isPhysical ||
            (file != null && GeneratedSourcesFilter.isGeneratedSourceByAnyFilter(file, psiClass.project)) ||
            psiClass.annotations.any { it.qualifiedName in GENERATED_ANNOTATIONS }
    }

    companion object {
        private val GENERATED_ANNOTATIONS = setOf(
            "javax.annotation.Generated",
            "javax.annotation.processing.Generated",
            "jakarta.annotation.Generated",
            "lombok.Generated",
            "org.immutables.value.Generated"
        )

        internal fun isSyntheticMethod(method: PsiMethod): Boolean =
            !method.isPhysical || method.nameIdentifier == null
    }

    private fun getAnnotationValue(annotation: PsiAnnotation, attributeName: String): String =
        RequirementsAnnotationValues.stringValue(annotation, attributeName)
}
