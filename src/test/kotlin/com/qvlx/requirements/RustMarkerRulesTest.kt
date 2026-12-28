package com.qvlx.requirements

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RustMarkerRulesTest {
    private val do178c = ComplianceFrameworks.get("DO178C")

    private fun marker(
        ids: List<String> = listOf("QVLX-SRS-001"),
        urls: List<String> = emptyList(),
        description: String = "",
        classification: String = ""
    ) = RustTraceParser.Marker(
        RustTraceParser.MarkerSyntax.ATTRIBUTE, 0, 1, ids, urls, description, classification, emptyList()
    )

    private fun policy(
        classification: Boolean = false,
        link: Boolean = false,
        rationale: Boolean = false,
        jiraBaseUrl: String = ""
    ) = RustMarkerRules.Policy(do178c, classification, link, rationale, jiraBaseUrl)

    @Test
    fun `complete evidence has no findings`() {
        val findings = RustMarkerRules.findings(
            marker(
                urls = listOf("https://qvlx.atlassian.net/browse/KAN-9"),
                description = "Implements the approved requirement",
                classification = "A"
            ),
            policy(classification = true, link = true, rationale = true),
            listOf("https://qvlx.atlassian.net/browse/KAN-9")
        )

        assertTrue(findings.isEmpty(), findings.toString())
    }

    @Test
    fun `invalid values and policy gaps use the Java inspection wording`() {
        val findings = RustMarkerRules.findings(
            marker(ids = emptyList(), urls = listOf("http://jira.example.com/browse/KAN-1"), classification = "ASIL D"),
            policy(link = true, rationale = true),
            emptyList()
        )

        assertEquals(
            listOf(
                "Invalid Jira URL format: http://jira.example.com/browse/KAN-1" to false,
                "Classification 'ASIL D' is not defined for RTCA DO-178C. Valid values: A, B, C, D, E. " +
                    "'ASIL D' is defined by ISO 26262; if that framework applies, select it in " +
                    "Settings | Tools | ${QvlxBrand.PRODUCT}" to true,
                "A valid external requirement link is required by the active project evidence policy" to true,
                "An implementation rationale is required by the active project evidence policy" to true
            ),
            findings.map { it.message to it.isError }
        )
    }

    @Test
    fun `missing identifiers, aliases, and Jira configuration are explained`() {
        assertEquals(
            listOf(
                "Requirements marker should specify at least one requirement ID or Jira URL",
                "A software level is required by the active project evidence policy"
            ),
            RustMarkerRules.findings(marker(ids = emptyList()), policy(classification = true), emptyList())
                .map { it.message }
        )
        assertEquals(
            listOf("Use the canonical software level 'A' instead of 'Level A'"),
            RustMarkerRules.findings(marker(classification = "Level A"), policy(), emptyList()).map { it.message }
        )
        assertEquals(
            listOf("A valid external requirement link is required; verify the configured Jira base URL"),
            RustMarkerRules.findings(
                marker(ids = listOf("KAN-9")),
                policy(link = true, jiraBaseUrl = "https://qvlx.atlassian.net"),
                emptyList()
            ).map { it.message }
        )
    }

    @Test
    fun `framework wording keeps acronyms and explains decomposition and other frameworks`() {
        val iso = RustMarkerRules.Policy(ComplianceFrameworks.get("ISO26262"), true, false, false, "")
        val sil = RustMarkerRules.Policy(ComplianceFrameworks.get("IEC61508"), false, false, false, "")

        val missing = RustMarkerRules.findings(marker(), iso, emptyList()).single()
        assertEquals("An ASIL is required by the active project evidence policy", missing.message)
        assertEquals(listOf("Add ASIL 'ASIL D'"), missing.fixes.map { it.name })
        assertEquals(
            listOf("Use the canonical ASIL 'ASIL B(D)' instead of 'B(D)'"),
            RustMarkerRules.findings(marker(classification = "B(D)"), iso, emptyList()).map { it.message }
        )
        assertEquals(
            listOf(
                "Classification 'ASIL D(B)' is not defined for ISO 26262. Valid values: ASIL D, ASIL C, ASIL B, " +
                    "ASIL A, QM, or a decomposition such as ASIL B(D) or QM(D)"
            ),
            RustMarkerRules.findings(marker(classification = "ASIL D(B)"), iso, emptyList()).map { it.message }
        )
        assertEquals(
            listOf(
                "Classification 'DAL A' is not defined for IEC 61508. Valid values: SIL 4, SIL 3, SIL 2, SIL 1. " +
                    "'DAL A' is defined by RTCA DO-178C, RTCA DO-178B, RTCA DO-254 and SAE ARP4754A/B; " +
                    "if one of them applies, select it in Settings | Tools | ${QvlxBrand.PRODUCT}"
            ),
            RustMarkerRules.findings(marker(classification = "DAL A"), sil, emptyList()).map { it.message }
        )
        assertTrue(RustMarkerRules.findings(marker(classification = "ASIL B(D)"), iso, emptyList()).isEmpty())
    }

    @Test
    fun `quick fixes match the Java annotation fixes`() {
        val missing = RustMarkerRules.findings(
            marker(ids = emptyList()),
            policy(classification = true, link = true, rationale = true),
            emptyList()
        )
        assertEquals(
            listOf(
                listOf(RustMarkerFix.SetArgument("Add requirement ID placeholder", "value", listOf("REQ-ID"))),
                listOf(RustMarkerFix.SetArgument("Add software level 'A'", "classification", listOf("A"))),
                listOf(
                    RustMarkerFix.SetArgument(
                        "Add Jira URL placeholder",
                        "jira_urls",
                        listOf(RequirementsAnnotationQuickFixLogic.JIRA_URL_PLACEHOLDER)
                    )
                ),
                listOf(
                    RustMarkerFix.SetArgument(
                        "Add implementation rationale placeholder",
                        "description",
                        listOf(RequirementsAnnotationQuickFixLogic.RATIONALE_PLACEHOLDER)
                    )
                )
            ),
            missing.map { it.fixes }
        )
        assertEquals(
            listOf("Set classification to 'A'", "Set classification to 'B'", "Set classification to 'C'",
                "Set classification to 'D'", "Set classification to 'E'"),
            RustMarkerRules.findings(marker(classification = "ZZ"), policy(), emptyList()).single().fixes.map { it.name }
        )
        assertEquals(
            listOf(RustMarkerFix.SetArgument("Canonicalize classification to 'A'", "classification", listOf("A"))),
            RustMarkerRules.findings(marker(classification = "Level A"), policy(), emptyList()).single().fixes
        )
        assertEquals(
            listOf(RustMarkerFix.AppendRequirementId("Add Jira issue key placeholder", "PROJECT-123")),
            RustMarkerRules.findings(
                marker(),
                policy(link = true, jiraBaseUrl = "https://qvlx.atlassian.net"),
                emptyList()
            ).single().fixes
        )
        assertTrue(
            RustMarkerRules.findings(
                marker(ids = listOf("KAN-9")),
                policy(link = true, jiraBaseUrl = "https://qvlx.atlassian.net"),
                emptyList()
            ).single().fixes.isEmpty()
        )
    }
}
