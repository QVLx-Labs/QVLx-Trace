package com.qvlx.requirements

import com.intellij.psi.PsiAnnotation
import com.intellij.psi.PsiArrayInitializerMemberValue
import com.intellij.psi.PsiElement

object RequirementsAnnotationValues {
    /** Prefer the framework-neutral name; retain level as a backwards-compatible DO-178-era alias. */
    fun classification(annotation: PsiAnnotation): String =
        stringValue(annotation, "classification").ifBlank { stringValue(annotation, "level") }

    fun stringValue(annotation: PsiAnnotation, name: String): String {
        val value = annotation.findAttributeValue(name) ?: return ""
        return evaluatedString(value)?.trim().orEmpty()
    }

    fun stringValues(annotation: PsiAnnotation, name: String): List<String> {
        val value = annotation.findAttributeValue(name) ?: return emptyList()
        return when (value) {
            is PsiArrayInitializerMemberValue -> value.initializers
                .mapNotNull(::evaluatedString)
                .map(String::trim)
                .filter(String::isNotEmpty)
            else -> listOfNotNull(evaluatedString(value)?.trim()?.takeIf(String::isNotEmpty))
        }
    }

    private fun evaluatedString(value: com.intellij.psi.PsiAnnotationMemberValue): String? {
        return com.intellij.psi.JavaPsiFacade.getInstance(value.project)
            .constantEvaluationHelper
            .computeConstantExpression(value as PsiElement, false) as? String
    }
}
