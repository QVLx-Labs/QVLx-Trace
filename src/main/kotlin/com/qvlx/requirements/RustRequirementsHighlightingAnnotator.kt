package com.qvlx.requirements

import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.editor.markup.TextAttributes
import com.intellij.psi.PsiElement

/** Highlights the names of Rust items that carry a requirements marker. */
class RustRequirementsHighlightingAnnotator : Annotator {

    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        val (_, item) = RustTraceFiles.itemNamedBy(element) ?: return
        val marker = item.marker ?: return
        val profile = RequirementsComplianceSettings.getInstance(element.project).profile()
        val info = listOfNotNull(
            marker.requirementIds.takeIf { it.isNotEmpty() }?.let { "Requirements: ${it.joinToString(", ")}" },
            marker.classification.takeIf { it.isNotEmpty() }?.let {
                "${profile.displayName} ${profile.classificationName}: $it"
            },
            marker.jiraUrls.takeIf { it.isNotEmpty() }?.let { "${it.size} Jira link(s)" }
        ).joinToString(" | ").ifEmpty { "Requirements traceability" }

        holder.newSilentAnnotation(HighlightSeverity.INFORMATION)
            .range(element.textRange)
            .enforcedTextAttributes(TextAttributes().apply {
                backgroundColor = RequirementsHighlightStyle.REQUIREMENTS_BACKGROUND
            })
            .tooltip(info)
            .create()
    }
}
