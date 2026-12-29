package com.qvlx.requirements

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CppMarkerQuickFixTest {
    private fun apply(source: String, fix: CppMarkerFix): String {
        val marker = requireNotNull(CppTraceParser.parse(source).items.single().marker)
        val replacement = requireNotNull(CppMarkerFixer.replacement(source, marker, fix))
        val result = source.replaceRange(replacement.start, replacement.end, replacement.text)
        assertTrue(
            CppTraceParser.parse(result).items.single().marker!!.problems.isEmpty(),
            result
        )
        return result
    }

    @Test
    fun `empty line marker gains an argument list`() {
        assertEquals(
            "/// @requirements(value = \"REQ-ID\")\nvoid run();",
            apply(
                "/// @requirements\nvoid run();",
                CppMarkerFix.SetArgument("fix", "value", listOf("REQ-ID"))
            )
        )
    }

    @Test
    fun `multiline block marker preserves comment prefixes`() {
        val rationale = RequirementsAnnotationQuickFixLogic.RATIONALE_PLACEHOLDER
        assertEquals(
            """
            /**
             * @requirements(
             *     value = "QVLX-SRS-038",
             *     classification = "A",
             *     description = "$rationale",
             * )
             */
            void run();
            """.trimIndent(),
            apply(
                """
                /**
                 * @requirements(
                 *     value = "QVLX-SRS-038",
                 *     classification = "A",
                 * )
                 */
                void run();
                """.trimIndent(),
                CppMarkerFix.SetArgument("fix", "description", listOf(rationale))
            )
        )
    }

    @Test
    fun `unterminated marker cannot be edited`() {
        val source = "/// @requirements(\"REQ-1\"\nvoid run();"
        val marker = requireNotNull(CppTraceParser.parse(source).items.single().marker)
        assertNull(
            CppMarkerFixer.replacement(
                source,
                marker,
                CppMarkerFix.SetArgument("fix", "classification", listOf("A"))
            )
        )
    }
}
