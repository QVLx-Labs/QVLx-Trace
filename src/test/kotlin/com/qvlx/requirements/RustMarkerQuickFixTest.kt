package com.qvlx.requirements

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RustMarkerQuickFixTest {
    private val rationale = RequirementsAnnotationQuickFixLogic.RATIONALE_PLACEHOLDER

    private fun apply(source: String, fix: RustMarkerFix): String {
        val marker = requireNotNull(RustTraceParser.parse(source).items.single().marker)
        val replacement = requireNotNull(RustMarkerFixer.replacement(source, marker, fix))
        val result = source.replaceRange(replacement.start, replacement.end, replacement.text)
        val fixed = requireNotNull(RustTraceParser.parse(result).items.single().marker)
        assertTrue(fixed.problems.isEmpty(), "$result\n${fixed.problems}")
        return result
    }

    private fun set(key: String, vararg values: String) = RustMarkerFix.SetArgument("fix", key, values.toList())

    @Test
    fun `markers without an argument list gain one`() {
        assertEquals(
            "#[requirements(value = \"REQ-ID\")]\npub fn run() {}",
            apply("#[requirements]\npub fn run() {}", set("value", "REQ-ID"))
        )
        assertEquals(
            "/// @requirements(value = \"REQ-ID\")\npub fn run() {}",
            apply("/// @requirements\npub fn run() {}", set("value", "REQ-ID"))
        )
        assertEquals(
            "#[requirements(classification = \"A\")]\npub fn run() {}",
            apply("#[requirements()]\npub fn run() {}", set("classification", "A"))
        )
    }

    @Test
    fun `existing values are replaced in place`() {
        assertEquals(
            "#[qvlx_trace::requirements(\"QVLX-SRS-001\", classification = \"A\", description = \"Kept\")]\npub fn run() {}",
            apply(
                "#[qvlx_trace::requirements(\"QVLX-SRS-001\", classification = \"ZZ\", description = \"Kept\")]\npub fn run() {}",
                set("classification", "A")
            )
        )
        assertEquals(
            """
            /// @requirements(
            ///     "QVLX-SRS-004",
            ///     jira_urls = "https://jira.example.com/browse/REQ-123",
            /// )
            pub fn run() {}
            """.trimIndent(),
            apply(
                """
                /// @requirements(
                ///     "QVLX-SRS-004",
                ///     jira_urls = [
                ///         "http://bad.example/KAN-1",
                ///     ],
                /// )
                pub fn run() {}
                """.trimIndent(),
                set("jira_urls", RequirementsAnnotationQuickFixLogic.JIRA_URL_PLACEHOLDER)
            )
        )
    }

    @Test
    fun `added arguments follow the marker layout`() {
        assertEquals(
            """
            impl Engine {
                #[requirements(
                    value = "QVLX-SRS-006",
                    classification = "C",
                    description = "$rationale",
                )]
                pub fn start(&self) {}
            }
            """.trimIndent(),
            apply(
                """
                impl Engine {
                    #[requirements(
                        value = "QVLX-SRS-006",
                        classification = "C",
                    )]
                    pub fn start(&self) {}
                }
                """.trimIndent(),
                set("description", rationale)
            )
        )
        assertEquals(
            """
            /// Engine type.
            ///
            /// @requirements(
            ///     value = ["QVLX-SRS-012", "QVLX-SRS-014"],
            ///     description = "Type",
            ///     classification = "A"
            /// )
            pub struct Engine;
            """.trimIndent(),
            apply(
                """
                /// Engine type.
                ///
                /// @requirements(
                ///     value = ["QVLX-SRS-012", "QVLX-SRS-014"],
                ///     description = "Type"
                /// )
                pub struct Engine;
                """.trimIndent(),
                set("classification", "A")
            )
        )
        assertEquals(
            "/** @requirements(\"QVLX-SRS-002\", description = \"$rationale\") */\npub const LIMIT: u8 = 3;",
            apply("/** @requirements(\"QVLX-SRS-002\") */\npub const LIMIT: u8 = 3;", set("description", rationale))
        )
    }

    @Test
    fun `issue keys are appended to positional or value IDs`() {
        val key = RustMarkerFix.AppendRequirementId("fix", RequirementsAnnotationQuickFixLogic.JIRA_ISSUE_KEY_PLACEHOLDER)
        assertEquals(
            "/// @requirements(\"QVLX-SRS-010\", \"PROJECT-123\", classification = \"D\")\npub fn check() {}",
            apply("/// @requirements(\"QVLX-SRS-010\", classification = \"D\")\npub fn check() {}", key)
        )
        assertEquals(
            "#[requirements(value = [\"QVLX-SRS-007\", \"PROJECT-123\"])]\npub fn check() {}",
            apply("#[requirements(value = \"QVLX-SRS-007\")]\npub fn check() {}", key)
        )
        assertEquals(
            "#[requirements(description = \"Why\", value = \"PROJECT-123\")]\npub fn check() {}",
            apply("#[requirements(description = \"Why\")]\npub fn check() {}", key)
        )
    }

    @Test
    fun `values are escaped and unterminated markers are left alone`() {
        assertEquals("\"a\\\"b\\\\c\\n\"", RustMarkerFixer.literal("a\"b\\c\n"))
        assertEquals("[\"A-1\", \"B-2\"]", RustMarkerFixer.render(listOf("A-1", "B-2")))

        val source = "/// @requirements(\"QVLX-SRS-001\"\npub fn run() {}"
        val marker = requireNotNull(RustTraceParser.parse(source).items.single().marker)
        assertNull(RustMarkerFixer.replacement(source, marker, set("classification", "A")))
    }
}
