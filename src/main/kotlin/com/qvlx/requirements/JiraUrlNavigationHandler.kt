package com.qvlx.requirements

import com.intellij.codeInsight.daemon.GutterIconNavigationHandler
import com.intellij.ide.BrowserUtil
import com.intellij.openapi.ui.popup.JBPopupFactory
import com.intellij.psi.PsiElement
import com.intellij.ui.awt.RelativePoint
import java.awt.event.MouseEvent

/**
 * Handles navigation from annotation to Jira URLs
 */
class JiraUrlNavigationHandler(
    private val jiraUrls: List<String>
) : GutterIconNavigationHandler<PsiElement> {
    
    override fun navigate(e: MouseEvent?, elt: PsiElement?) {
        if (jiraUrls.isEmpty()) {
            return
        }
        
        if (jiraUrls.size == 1) {
            // Single URL - open directly
            BrowserUtil.browse(jiraUrls.first())
        } else {
            // Multiple URLs - show popup menu
            val list = JBPopupFactory.getInstance()
                .createPopupChooserBuilder(jiraUrls)
                .setTitle("Select Jira Requirement")
                .setItemChosenCallback { url -> BrowserUtil.browse(url) }
                .createPopup()
            
            if (e != null) {
                list.show(RelativePoint(e))
            }
        }
    }
    
}
