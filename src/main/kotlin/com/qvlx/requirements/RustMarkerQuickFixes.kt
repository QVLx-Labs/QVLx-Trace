package com.qvlx.requirements

import com.intellij.codeInsight.intention.FileModifier
import com.intellij.codeInspection.LocalQuickFix
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDocumentManager

/**
 * Quick-fix actions for Rust requirements markers. They mirror the Java annotation
 * quick fixes, with the same names and placeholder values.
 */
sealed interface RustMarkerFix {
    val name: String

    /** Sets [key] to [values], replacing an existing value or adding the argument. */
    data class SetArgument(override val name: String, val key: String, val values: List<String>) : RustMarkerFix

    /** Adds [id] after the marker's existing requirement IDs. */
    data class AppendRequirementId(override val name: String, val id: String) : RustMarkerFix
}

/** Computes source edits for [RustMarkerFix] without reformatting the rest of the marker. */
object RustMarkerFixer {
    data class Replacement(val start: Int, val end: Int, val text: String)

    fun replacement(source: CharSequence, marker: RustTraceParser.Marker, fix: RustMarkerFix): Replacement? {
        val edits = marker.edits ?: return null
        return when (fix) {
            is RustMarkerFix.SetArgument -> {
                val rendered = render(fix.values)
                edits.values[fix.key]?.let { Replacement(it.start, it.end, rendered) }
                    ?: insertion(source, marker, edits, "${fix.key} = $rendered")
            }
            is RustMarkerFix.AppendRequirementId -> {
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

    /** A single value renders as a string literal, several as an array, like the Java fixes. */
    fun render(values: List<String>): String =
        if (values.size == 1) literal(values.single()) else values.joinToString(prefix = "[", postfix = "]") { literal(it) }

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
                    append("\\u{%x}".format(character.code))
                } else {
                    append(character)
                }
            }
        }
        append('"')
    }

    private fun insertion(
        source: CharSequence,
        marker: RustTraceParser.Marker,
        edits: RustTraceParser.MarkerEdits,
        argument: String
    ): Replacement {
        val at = edits.insertOffset
        val lastStart = edits.lastArgumentStart
        val text = when {
            !edits.hasArgumentList -> "($argument)"
            lastStart == null -> argument
            else -> continuationPrefix(source, marker, lastStart)?.let { ",\n$it$argument" } ?: ", $argument"
        }
        return Replacement(at, at, text)
    }

    /**
     * For a marker whose arguments span lines, the indentation (and doc-comment
     * prefix) of the last argument's line, so an added argument gets its own line.
     */
    private fun continuationPrefix(source: CharSequence, marker: RustTraceParser.Marker, lastStart: Int): String? {
        val lineStart = lastIndexOf(source, '\n', lastStart - 1) + 1
        if (lineStart <= marker.startOffset) return null
        var k = lineStart
        fun skipBlanks() {
            while (k < lastStart && (source[k] == ' ' || source[k] == '\t')) k++
        }
        skipBlanks()
        if (marker.syntax == RustTraceParser.MarkerSyntax.DOC_COMMENT) {
            when {
                startsWith(source, k, "///") || startsWith(source, k, "//!") -> k += 3
                k < lastStart && source[k] == '*' -> k++
            }
            skipBlanks()
        }
        return source.subSequence(lineStart, k).toString()
    }

    private fun lastIndexOf(source: CharSequence, character: Char, from: Int): Int {
        var k = from
        while (k >= 0 && source[k] != character) k--
        return k
    }

    private fun startsWith(source: CharSequence, at: Int, prefix: String): Boolean =
        at + prefix.length <= source.length && source.subSequence(at, at + prefix.length).toString() == prefix
}

/** Applies a [RustMarkerFix] to the marker that starts at the problem's start offset. */
class RustMarkerQuickFix(@FileModifier.SafeFieldForPreview private val fix: RustMarkerFix) : LocalQuickFix {
    override fun getName(): String = fix.name

    override fun getFamilyName(): String = "Fix requirements marker"

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val element = descriptor.psiElement ?: return
        val document = element.containingFile?.viewProvider?.document ?: return
        val markerStart = element.textRange.startOffset + (descriptor.textRangeInElement?.startOffset ?: 0)
        val documentManager = PsiDocumentManager.getInstance(project)
        documentManager.doPostponedOperationsAndUnblockDocument(document)
        val source = document.charsSequence
        val marker = RustTraceParser.parse(source).items
            .firstNotNullOfOrNull { item -> item.marker?.takeIf { it.startOffset == markerStart } }
            ?: return
        val replacement = RustMarkerFixer.replacement(source, marker, fix) ?: return
        document.replaceString(replacement.start, replacement.end, replacement.text)
        documentManager.commitDocument(document)
    }
}
