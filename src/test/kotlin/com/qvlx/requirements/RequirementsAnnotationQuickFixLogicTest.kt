package com.qvlx.requirements

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RequirementsAnnotationQuickFixLogicTest {
    @Test
    fun `known aliases produce a canonical classification replacement`() {
        val fixes = RequirementsAnnotationQuickFixLogic.classificationFixes(
            ComplianceFrameworks.get("DO178C"),
            "Software Level A"
        )

        assertEquals(listOf("A"), fixes)
    }

    @Test
    fun `unknown classifications offer every active profile label`() {
        val profile = ComplianceFrameworks.get("ISO26262")

        assertEquals(
            profile.classifications.map { it.label },
            RequirementsAnnotationQuickFixLogic.classificationFixes(profile, "Unknown")
        )
    }

    @Test
    fun `profiles without configured labels do not invent classifications`() {
        assertTrue(
            RequirementsAnnotationQuickFixLogic.classificationFixes(
                ComplianceFrameworks.get("ISO8800"),
                "Unknown"
            ).isEmpty()
        )
    }

    @Test
    fun `jira key helper preserves identifiers and appends one valid placeholder`() {
        val existing = listOf("REQ ID", "customer-reference")

        val updated = RequirementsAnnotationQuickFixLogic.withJiraIssueKey(existing)

        assertEquals(existing + "PROJECT-123", updated)
        assertTrue(RequirementsAnnotationQuickFixLogic.hasJiraIssueKey(updated))
        assertFalse(RequirementsAnnotationQuickFixLogic.hasJiraIssueKey(existing))
    }

    @Test
    fun `jira key helper leaves a valid issue list unchanged`() {
        val existing = listOf("PROJ_2-42")

        assertEquals(
            existing,
            RequirementsAnnotationQuickFixLogic.withJiraIssueKey(existing)
        )
    }

    @Test
    fun `external link fixes never invent a URL when a Jira base is configured`() {
        assertEquals(
            RequirementsAnnotationQuickFixLogic.ExternalLinkAction.ADD_ISSUE_KEY,
            RequirementsAnnotationQuickFixLogic.externalLinkAction(
                "https://company.atlassian.net",
                listOf("not-a-jira-key")
            )
        )
        assertEquals(
            RequirementsAnnotationQuickFixLogic.ExternalLinkAction.VERIFY_CONFIGURATION,
            RequirementsAnnotationQuickFixLogic.externalLinkAction(
                "https://company.atlassian.net",
                listOf("PROJ-42")
            )
        )
    }

    @Test
    fun `external link placeholder is available only without a Jira base`() {
        assertEquals(
            RequirementsAnnotationQuickFixLogic.ExternalLinkAction.ADD_URL,
            RequirementsAnnotationQuickFixLogic.externalLinkAction("", listOf("PROJ-42"))
        )
    }

    @Test
    fun `annotation literals safely escape Java string content`() {
        assertEquals(
            "\"path\\\\to\\\"quoted\\\"\\nline\"",
            RequirementsAnnotationQuickFixLogic.annotationLiteral("path\\to\"quoted\"\nline")
        )
    }
}
