package com.qvlx.requirements

import com.intellij.psi.PsiAnnotation
import com.intellij.psi.PsiModifierListOwner

object RequirementsAnnotationApi {
    const val CURRENT_FQN = "com.qvlx.requirements.Requirements"
    const val PREVIOUS_FQN = "io.github.stashakkori.requirements.Requirements"
    const val LEGACY_FQN = "org.example.requirements.Requirements"

    val supportedFqns: Set<String> = setOf(CURRENT_FQN, PREVIOUS_FQN, LEGACY_FQN)

    fun isRequirementsAnnotation(annotation: PsiAnnotation): Boolean =
        annotation.qualifiedName in supportedFqns

    fun findRequirementsAnnotation(element: PsiModifierListOwner): PsiAnnotation? {
        val modifierList = element.modifierList ?: return null
        return supportedFqns.asSequence()
            .mapNotNull(modifierList::findAnnotation)
            .firstOrNull()
    }
}
