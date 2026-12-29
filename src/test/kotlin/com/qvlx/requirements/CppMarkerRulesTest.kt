package com.qvlx.requirements

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CppMarkerRulesTest {
    private fun marker(text: String): CppTraceParser.Marker =
        requireNotNull(CppTraceParser.parse("$text\nvoid run();").items.single().marker)

    private fun policy(
        classification: Boolean = false,
        link: Boolean = false,
        rationale: Boolean = false
    ) = CppMarkerRules.Policy(
        ComplianceFrameworks.get("DO178C"),
        classification,
        link,
        rationale,
        ""
    )

    @Test
    fun `complete evidence has no findings`() {
        val marker = marker(
            "/// @requirements(\"KAN-9\", jira_urls = \"https://qvlx.atlassian.net/browse/KAN-9\", " +
                "classification = \"A\", description = \"Implements the requirement\")"
        )
        assertTrue(
            CppMarkerRules.findings(
                marker,
                policy(classification = true, link = true, rationale = true),
                listOf("https://qvlx.atlassian.net/browse/KAN-9")
            ).isEmpty()
        )
    }

    @Test
    fun `policy findings use shared wording and quick fixes`() {
        val findings = CppMarkerRules.findings(
            marker("/// @requirements"),
            policy(classification = true, link = true, rationale = true),
            emptyList()
        )

        assertEquals(
            listOf(
                "Requirements marker should specify at least one requirement ID or Jira URL",
                "A software level is required by the active project evidence policy",
                "A valid external requirement link is required by the active project evidence policy",
                "An implementation rationale is required by the active project evidence policy"
            ),
            findings.map { it.message }
        )
        assertEquals(
            listOf(
                "Add requirement ID placeholder",
                "Add software level 'A'",
                "Add Jira URL placeholder",
                "Add implementation rationale placeholder"
            ),
            findings.map { it.fixes.single().name }
        )
    }
}
