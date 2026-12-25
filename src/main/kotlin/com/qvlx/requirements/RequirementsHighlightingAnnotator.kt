package com.qvlx.requirements

import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.editor.markup.TextAttributes
import com.intellij.psi.*
import com.intellij.ui.JBColor
import java.awt.Color
import java.awt.Font

/**
 * Highlights code elements that have @Requirements annotations
 */
class RequirementsHighlightingAnnotator : Annotator {

    companion object {
        val REQUIREMENTS_BACKGROUND = JBColor(
            Color(232, 255, 232),  // Light green for light theme
            Color(40, 55, 40)       // Dark green for dark theme
        )

    }

    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        // Only process Java identifiers
        if (element !is PsiIdentifier) {
            return
        }

        val parent = element.parent
        if (parent !is PsiModifierListOwner) {
            return
        }

        // Only highlight name identifiers
        val isNameIdentifier = when (parent) {
            is PsiMethod -> element == parent.nameIdentifier
            is PsiClass -> element == parent.nameIdentifier
            is PsiField -> element == parent.nameIdentifier
            else -> false
        }

        if (!isNameIdentifier) {
            return
        }

        val modifierList = parent.modifierList ?: return
        val annotation = RequirementsAnnotationApi.findRequirementsAnnotation(parent) ?: return

        // Get requirement info
        val requirementIds = RequirementsAnnotationValues.stringValues(annotation, "value")
        val jiraUrls = RequirementsAnnotationValues.stringValues(annotation, "jiraUrls")
        val level = RequirementsAnnotationValues.classification(annotation)

        // Build info message
        val profile = RequirementsComplianceSettings.getInstance(parent.project).profile()
        val info = buildInfoMessage(requirementIds, jiraUrls, level, profile.displayName, profile.classificationName)

        // Create text attributes with enforced background color
        val textAttributes = TextAttributes().apply {
            backgroundColor = REQUIREMENTS_BACKGROUND
        }

        // Create highlighting annotation with enforced attributes
        holder.newSilentAnnotation(HighlightSeverity.INFORMATION)
            .range(element.textRange)
            .enforcedTextAttributes(textAttributes)
            .tooltip(info)
            .create()
    }

    private fun buildInfoMessage(
        requirementIds: List<String>,
        jiraUrls: List<String>,
        level: String,
        frameworkName: String,
        classificationName: String
    ): String {
        val parts = mutableListOf<String>()

        if (requirementIds.isNotEmpty()) {
            parts.add("Requirements: ${requirementIds.joinToString(", ")}")
        }

        if (level.isNotEmpty()) {
            parts.add("$frameworkName $classificationName: $level")
        }

        if (jiraUrls.isNotEmpty()) {
            parts.add("${jiraUrls.size} Jira link(s)")
        }

        return if (parts.isEmpty()) {
            "Requirements traceability"
        } else {
            parts.joinToString(" | ")
        }
    }

}
