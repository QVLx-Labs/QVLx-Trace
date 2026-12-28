package com.qvlx.requirements

import com.intellij.codeInspection.InspectionManager
import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil

/**
 * Validates Rust requirements markers: argument syntax, placement, Jira links,
 * profile classifications, and the project's evidence policy.
 */
class RustRequirementsMarkerInspection : LocalInspectionTool() {

    override fun checkFile(
        file: PsiFile,
        manager: InspectionManager,
        isOnTheFly: Boolean
    ): Array<ProblemDescriptor> {
        val analysis = RustTraceFiles.analysis(file)
        if (analysis.items.none { it.marker != null } && analysis.strayMarkers.isEmpty()) {
            return ProblemDescriptor.EMPTY_ARRAY
        }
        val project = file.project
        val settings = RequirementsComplianceSettings.getInstance(project)
        val policy = RustMarkerRules.Policy(
            profile = settings.profile(),
            requireClassification = settings.requireClassification(),
            requireExternalLink = settings.requireExternalLink(),
            requireRationale = settings.requireDescription(),
            jiraBaseUrl = settings.jiraBaseUrl()
        )
        val length = file.textLength
        val problems = mutableListOf<ProblemDescriptor>()

        fun report(start: Int, end: Int, message: String, type: ProblemHighlightType, fixes: List<RustMarkerFix> = emptyList()) {
            val safeStart = start.coerceIn(0, length)
            val safeEnd = end.coerceIn(safeStart, length)
            if (safeEnd == safeStart) return
            // Anchor on the enclosing element so quick fixes still find the marker after earlier edits.
            val first = file.findElementAt(safeStart)
            val last = file.findElementAt(safeEnd - 1)
            val anchor = (if (first != null && last != null) PsiTreeUtil.findCommonParent(first, last) else null) ?: file
            val anchorStart = anchor.textRange.startOffset
            problems += manager.createProblemDescriptor(
                anchor,
                TextRange(safeStart - anchorStart, safeEnd - anchorStart),
                message,
                type,
                isOnTheFly,
                *fixes.map(::RustMarkerQuickFix).toTypedArray()
            )
        }

        analysis.items.mapNotNull { it.marker }.forEach { marker ->
            marker.problems.forEach {
                report(it.startOffset, it.endOffset, it.message, ProblemHighlightType.WARNING)
            }
            val resolved = RequirementsLinks.resolve(project, marker.requirementIds, marker.jiraUrls)
            RustMarkerRules.findings(marker, policy, resolved).forEach {
                report(
                    marker.startOffset,
                    marker.endOffset,
                    it.message,
                    if (it.isError) ProblemHighlightType.ERROR else ProblemHighlightType.WARNING,
                    it.fixes
                )
            }
        }
        analysis.strayMarkers.forEach { stray ->
            report(stray.marker.startOffset, stray.marker.endOffset, stray.reason, ProblemHighlightType.WARNING)
        }
        return problems.toTypedArray()
    }
}
