package com.qvlx.requirements

import com.intellij.openapi.project.Project
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.openapi.util.Key
import com.intellij.ui.content.ContentFactory

/**
 * Factory for creating the Requirements Traceability tool window
 */
class RequirementsToolWindowFactory : ToolWindowFactory {

    companion object {
        private val CONTENT_KEY = Key.create<RequirementsToolWindowContent>(
            "com.qvlx.requirements.toolWindowContent"
        )

        fun getInstance(project: Project): RequirementsToolWindowContent? {
            return project.getUserData(CONTENT_KEY)
        }

        fun clearInstance(project: Project, content: RequirementsToolWindowContent) {
            if (project.getUserData(CONTENT_KEY) === content) {
                project.putUserData(CONTENT_KEY, null)
            }
        }
    }

    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val requirementsToolWindow = RequirementsToolWindowContent(project)
        project.putUserData(CONTENT_KEY, requirementsToolWindow)

        val content = ContentFactory.getInstance().createContent(
            requirementsToolWindow.getContent(),
            QvlxBrand.PRODUCT,
            false
        )
        content.setDisposer(requirementsToolWindow)
        toolWindow.contentManager.addContent(content)
    }

    override fun shouldBeAvailable(project: Project): Boolean = true
}
