package com.qvlx.requirements

import com.intellij.codeInsight.daemon.GutterIconNavigationHandler
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.psi.PsiElement
import java.awt.event.MouseEvent

/**
 * Navigation handler that opens the QVLx Trace tool window
 * and navigates to the entry for the clicked element
 */
class RequirementsTableNavigationHandler(
    private val project: Project,
    private val elementName: String,
    private val isTestSource: Boolean,
    private val isField: Boolean,
    private val isPrivate: Boolean,
    private val isProjectSource: Boolean
) : GutterIconNavigationHandler<PsiElement> {

    override fun navigate(e: MouseEvent?, elt: PsiElement?) {
        // Open the QVLx Trace tool window
        val toolWindowManager = ToolWindowManager.getInstance(project)
        val toolWindow = toolWindowManager.getToolWindow(QvlxBrand.TOOL_WINDOW_TITLE)

        if (toolWindow != null) {
            // Activate the tool window (bring it to front and focus)
            toolWindow.activate {
                // Get the tool window content instance and navigate to the specific entry
                val toolWindowContent = RequirementsToolWindowFactory.getInstance(project)
                toolWindowContent?.navigateToEntry(
                    elementName,
                    includeTests = isTestSource,
                    includeFields = isField,
                    includePrivate = isPrivate,
                    isProjectSource = isProjectSource
                )
            }
        }
    }
}
