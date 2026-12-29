package com.qvlx.requirements

import com.intellij.codeInsight.intention.FileModifier
import com.intellij.codeInspection.LocalQuickFix
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDocumentManager

sealed interface CppMarkerFix {
    val name: String

    data class SetArgument(override val name: String, val key: String, val values: List<String>) : CppMarkerFix
    data class AppendRequirementId(override val name: String, val id: String) : CppMarkerFix
}

/** Computes source-preserving edits for C/C++ comment markers. */
object CppMarkerFixer {
    data class Replacement(val start: Int, val end: Int, val text: String)

    fun replacement(source: CharSequence, marker: CppTraceParser.Marker, fix: CppMarkerFix): Replacement? {
        val edits = marker.edits ?: return null
        return when (fix) {
            is CppMarkerFix.SetArgument -> {
                val rendered = render(fix.values)
                edits.values[fix.key]?.let { Replacement(it.start, it.end, rendered) }
                    ?: insertion(source, marker, edits, "${fix.key} = $rendered")
            }
            is CppMarkerFix.AppendRequirementId -> {
                val positional = edits.positional
                val value = edits.values["value"]
                when {
                    positional != null -> Replacement(positional.end, positional.end, ", ${literal(fix.id)}")
                    value != null -> Replacement(value.start, value.end, render(marker.requirementIds + fix.id))
                    else -> insertion(source, marker, edits, "value = ${literal(fix.id)}")
                }
            }
        }
    }

    fun render(values: List<String>): String =
        if (values.size == 1) literal(values.single()) else values.joinToString(prefix = "[", postfix = "]") {
            literal(it)
        }

    fun literal(value: String): String = buildString {
        append('"')
        value.forEach { character ->
            when (character) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\u0000' -> append("\\0")
                else -> if (character.code < 0x20 || character.code == 0x7f) {
                    append("\\u%04x".format(character.code))
                } else {
                    append(character)
                }
            }
        }
        append('"')
    }

    private fun insertion(
        source: CharSequence,
        marker: CppTraceParser.Marker,
        edits: CppTraceParser.MarkerEdits,
        argument: String
    ): Replacement {
        val hasTrailingComma = edits.insertOffset < source.length &&
            source[edits.insertOffset] == ','
        val at = if (hasTrailingComma) edits.insertOffset + 1 else edits.insertOffset
        val text = when {
            !edits.hasArgumentList -> "($argument)"
            edits.lastArgumentStart == null -> argument
            else -> continuationPrefix(source, marker.startOffset, edits.lastArgumentStart)
                ?.let { prefix ->
                    if (hasTrailingComma) "\n$prefix$argument," else ",\n$prefix$argument"
                }
                ?: if (hasTrailingComma) " $argument" else ", $argument"
        }
        return Replacement(at, at, text)
    }

    private fun continuationPrefix(source: CharSequence, markerStart: Int, lastStart: Int): String? {
        val lineStart = lastIndexOf(source, '\n', lastStart - 1) + 1
        if (lineStart <= markerStart) return null
        var k = lineStart
        while (k < lastStart && (source[k] == ' ' || source[k] == '\t')) k++
        when {
            startsWith(source, k, "///") || startsWith(source, k, "//!") -> k += 3
            k < lastStart && source[k] == '*' -> k++
        }
        while (k < lastStart && (source[k] == ' ' || source[k] == '\t')) k++
        return source.subSequence(lineStart, k).toString().takeIf { it.isNotEmpty() }
    }

    private fun lastIndexOf(source: CharSequence, character: Char, from: Int): Int {
        var k = from
        while (k >= 0 && source[k] != character) k--
        return k
    }

    private fun startsWith(source: CharSequence, at: Int, prefix: String): Boolean =
        at + prefix.length <= source.length &&
            source.subSequence(at, at + prefix.length).toString() == prefix
}

class CppMarkerQuickFix(
    @FileModifier.SafeFieldForPreview private val fix: CppMarkerFix
) : LocalQuickFix {
    override fun getName(): String = fix.name

    override fun getFamilyName(): String = "Fix requirements marker"

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val element = descriptor.psiElement ?: return
        val document = element.containingFile?.viewProvider?.document ?: return
        val markerStart = element.textRange.startOffset +
            (descriptor.textRangeInElement?.startOffset ?: 0)
        val documentManager = PsiDocumentManager.getInstance(project)
        documentManager.doPostponedOperationsAndUnblockDocument(document)
        val result = CppTraceParser.parse(document.charsSequence)
        val marker = (result.items.mapNotNull { it.marker } +
            result.strayMarkers.map { it.marker })
            .firstOrNull { it.startOffset == markerStart } ?: return
        val replacement = CppMarkerFixer.replacement(document.charsSequence, marker, fix) ?: return
        document.replaceString(replacement.start, replacement.end, replacement.text)
        documentManager.commitDocument(document)
    }
}
