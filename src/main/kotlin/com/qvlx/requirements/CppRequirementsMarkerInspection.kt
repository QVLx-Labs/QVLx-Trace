package com.qvlx.requirements

import com.intellij.codeInspection.InspectionManager
import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil

/** Validates C/C++ documentation markers without depending on C/C++ PSI. */
class CppRequirementsMarkerInspection : LocalInspectionTool() {
    override fun checkFile(
        file: PsiFile,
        manager: InspectionManager,
        isOnTheFly: Boolean
    ): Array<ProblemDescriptor> {
        if (!CppTraceFiles.isSupportedHost()) return ProblemDescriptor.EMPTY_ARRAY
        val analysis = CppTraceFiles.analysis(file)
        if (analysis.items.none { it.marker != null } && analysis.strayMarkers.isEmpty()) {
            return ProblemDescriptor.EMPTY_ARRAY
        }

        val settings = RequirementsComplianceSettings.getInstance(file.project)
        val policy = CppMarkerRules.Policy(
            settings.profile(),
            settings.requireClassification(),
            settings.requireExternalLink(),
            settings.requireDescription(),
            settings.jiraBaseUrl()
        )
        val descriptors = mutableListOf<ProblemDescriptor>()
        val duplicateMarkedIdentities = CppTraceFiles.duplicateMarkedIdentities(file.project)
        fun report(
            start: Int,
            end: Int,
            message: String,
            type: ProblemHighlightType,
            fixes: List<CppMarkerFix> = emptyList()
        ) {
            val safeStart = start.coerceIn(0, file.textLength)
            val safeEnd = end.coerceIn(safeStart, file.textLength)
            if (safeStart == safeEnd) return
            val first = file.findElementAt(safeStart)
            val last = file.findElementAt(safeEnd - 1)
            val anchor = (if (first != null && last != null) {
                PsiTreeUtil.findCommonParent(first, last)
            } else {
                null
            }) ?: file
            val anchorStart = anchor.textRange.startOffset
            descriptors += manager.createProblemDescriptor(
                anchor,
                TextRange(safeStart - anchorStart, safeEnd - anchorStart),
                message,
                type,
                isOnTheFly,
                *fixes.map(::CppMarkerQuickFix).toTypedArray()
            )
        }

        analysis.items.filter { it.marker != null }.forEach { item ->
            val marker = item.marker!!
            if (file.virtualFile != null &&
                CppTraceFiles.markerIdentity(file.virtualFile!!, item) in duplicateMarkedIdentities
            ) {
                report(
                    marker.startOffset,
                    marker.endOffset,
                    "Only one C/C++ declaration or definition should carry a requirements marker; " +
                        "remove the duplicate marker from this occurrence",
                    ProblemHighlightType.WARNING
                )
            }
            marker.problems.forEach {
                report(it.startOffset, it.endOffset, it.message, ProblemHighlightType.WARNING)
            }
            val links = RequirementsLinks.resolve(
                file.project,
                marker.requirementIds,
                marker.jiraUrls
            )
            CppMarkerRules.findings(marker, policy, links).forEach { finding ->
                report(
                    marker.startOffset,
                    marker.endOffset,
                    finding.message,
                    if (finding.isError) ProblemHighlightType.ERROR else ProblemHighlightType.WARNING,
                    finding.fixes
                )
            }
        }
        analysis.strayMarkers.forEach {
            report(
                it.marker.startOffset,
                it.marker.endOffset,
                it.reason,
                ProblemHighlightType.WARNING
            )
        }
        return descriptors.toTypedArray()
    }
}
