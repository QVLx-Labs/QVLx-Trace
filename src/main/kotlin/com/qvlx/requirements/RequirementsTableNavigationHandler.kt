package com.qvlx.requirements

import com.intellij.codeInsight.daemon.GutterIconNavigationHandler
import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindowManager
import com.intellij.psi.PsiElement
import java.awt.event.MouseEvent

/**
 * Navigation handler that opens the Requirements Traceability tool window
 * and navigates to the entry for the clicked element
 */
class RequirementsTableNavigationHandler(
    private val project: Project,
    private val elementName: String
) : GutterIconNavigationHandler<PsiElement> {

    override fun navigate(e: MouseEvent?, elt: PsiElement?) {
        // Open the Requirements Traceability tool window
        val toolWindowManager = ToolWindowManager.getInstance(project)
        val toolWindow = toolWindowManager.getToolWindow("Requirements Traceability")

        if (toolWindow != null) {
            // Activate the tool window (bring it to front and focus)
            toolWindow.activate {
                // Get the tool window content instance and navigate to the specific entry
                val toolWindowContent = RequirementsToolWindowFactory.getInstance(project)
                toolWindowContent?.navigateToEntry(elementName)
            }
        }
    }
}
