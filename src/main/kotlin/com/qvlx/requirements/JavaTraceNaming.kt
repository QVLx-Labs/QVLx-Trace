package com.qvlx.requirements

import com.intellij.psi.PsiClass
import com.intellij.psi.PsiElement
import com.intellij.psi.SyntaxTraverser
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiTreeUtil

/**
 * Trace names for Java classes. Named classes keep their qualified source names
 * (`pkg.Outer.Inner`). Local and anonymous classes, which have no qualified name,
 * get javac's binary names below their enclosing class (`pkg.Outer$1Local`,
 * `pkg.Outer$1`), the names that also appear in stack traces and coverage reports.
 */
internal object JavaTraceNaming {

    fun className(psiClass: PsiClass): String {
        psiClass.qualifiedName?.let { return it }
        val enclosing = enclosingClass(psiClass) ?: return psiClass.name ?: "Unknown"
        return "${className(enclosing)}\$${localIndex(psiClass, enclosing)}${psiClass.name.orEmpty()}"
    }

    /** Short name for tables: the source name of named classes, the binary suffix form of the others. */
    fun simpleClassName(psiClass: PsiClass): String =
        if (psiClass.qualifiedName != null) psiClass.name ?: "Unknown" else className(psiClass).substringAfterLast('.')

    /** Anonymous classes (including enum constant bodies) whose nearest named enclosing class is [owner]. */
    fun anonymousClassesOf(owner: PsiClass): List<PsiClass> =
        SyntaxTraverser.psiTraverser(owner).filter(PsiClass::class.java).toList()
            .filter { it !== owner && it.name == null && nearestNamedClass(it) == owner }

    private fun enclosingClass(element: PsiElement): PsiClass? = PsiTreeUtil.getParentOfType(element, PsiClass::class.java, true)

    private fun nearestNamedClass(psiClass: PsiClass): PsiClass? {
        var current = enclosingClass(psiClass)
        while (current != null && current.name == null) current = enclosingClass(current)
        return current
    }

    /**
     * javac numbers local and anonymous classes per enclosing class and simple name,
     * in source order: the first anonymous class is `$1`, the first local `Local` is `$1Local`.
     */
    private fun localIndex(psiClass: PsiClass, enclosing: PsiClass): Int {
        val indexes = CachedValuesManager.getProjectPsiDependentCache(enclosing) { owner ->
            val counters = mutableMapOf<String, Int>()
            SyntaxTraverser.psiTraverser(owner).filter(PsiClass::class.java).toList()
                .filter { it !== owner && it.qualifiedName == null && enclosingClass(it) == owner }
                .associateWith { candidate ->
                    val key = candidate.name.orEmpty()
                    (counters.getOrDefault(key, 0) + 1).also { counters[key] = it }
                }
        }
        return indexes[psiClass] ?: 1
    }
}
