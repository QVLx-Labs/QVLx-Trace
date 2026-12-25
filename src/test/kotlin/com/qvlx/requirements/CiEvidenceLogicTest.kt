package com.qvlx.requirements

import com.qvlx.traceevidence.TraceEvidenceDiff
import com.qvlx.traceevidence.TraceEvidenceExitCode
import com.qvlx.traceevidence.TraceEvidenceIssueReference
import com.qvlx.traceevidence.TraceEvidenceVerificationResult
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class CiEvidenceLogicTest {
    @Test
    fun `gradle command quotes paths and includes optional baseline`() {
        assertEquals(
            ".\\gradlew.bat verifyTraceEvidence \"-PtraceEvidence=C:\\work\\current report.json\" " +
                "\"-PtraceBaselineEvidence=C:\\work\\baseline.json\"",
            CiEvidenceLogic.renderGradleCommand(
                "C:\\work\\current report.json",
                "C:\\work\\baseline.json"
            )
        )
    }

    @Test
    fun `gradle command omits blank baseline and supports unix wrapper`() {
        assertEquals(
            "./gradlew verifyTraceEvidence \"-PtraceEvidence=/work/current.json\"",
            CiEvidenceLogic.renderGradleCommand("/work/current.json", "  ", windows = false)
        )
    }

    @Test
    fun `gradle command rejects shell-unsafe path delimiters`() {
        assertThrows<IllegalArgumentException> {
            CiEvidenceLogic.renderGradleCommand("current.json\nwhoami", null)
        }

        @Test
        fun `malformed current path becomes deterministic format error before verifier io`() {
            val result = CiEvidenceLogic.verify("broken\u0000path.json", null)

            assertEquals(TraceEvidenceExitCode.FORMAT_ERROR, result.exitCode)
            assertEquals("broken\u0000path.json", result.currentPath)
            assertNull(result.report)
            assertTrue(result.formatErrors.single().startsWith("Invalid current report path:"))
        }
        assertThrows<IllegalArgumentException> {
            CiEvidenceLogic.renderGradleCommand("current\".json", null)
        }
    }

    @Test
    fun `presentation includes stable result sections and numeric exit code`() {
        val result = TraceEvidenceVerificationResult(
            exitCode = TraceEvidenceExitCode.POLICY_GAPS,
            currentPath = "current.json",
            baselinePath = "baseline.json",
            report = null,
            diff = TraceEvidenceDiff(
                newArtifacts = listOf("Method:z", "Method:a"),
                changedArtifacts = listOf("Field:b"),
                removedArtifacts = listOf("Class:old"),
                newIssues = listOf(issue("Method:z", "MISSING_LINK"))
            ),
            policyGaps = listOf(
                issue("Method:z", "MISSING_LINK"),
                issue("Class:a", "MISSING_CLASSIFICATION")
            ),
            formatErrors = emptyList()
        )

        val text = CiEvidenceLogic.present(result)

        assertTrue(text.startsWith("Status: POLICY_GAPS\nExit code: 1\nCurrent report: current.json"))
        assertTrue(text.contains("Policy gaps (2)"))
        val policySection = text.substringAfter("Policy gaps (2)").substringBefore("\n\nDiff")
        assertTrue(policySection.indexOf("Class:a") < policySection.indexOf("Method:z"))
        val newArtifactsSection = text.substringAfter("- New artifacts (2)").substringBefore("- Changed artifacts")
        assertTrue(newArtifactsSection.indexOf("Method:a") < newArtifactsSection.indexOf("Method:z"))
        assertTrue(text.contains("- New artifacts (2)"))
        assertTrue(text.contains("- Changed artifacts (1)"))
        assertTrue(text.contains("- Removed artifacts (1)"))
        assertTrue(text.contains("- New issues (1)"))
    }

    @Test
    fun `format presentation is deterministic and contains no policy gap on invalid report`() {
        val text = CiEvidenceLogic.present(
            CiEvidenceLogic.failureResult(
                "broken.json",
                null,
                "cannot parse JSON: unexpected token"
            )
        )

        assertTrue(text.contains("Status: FORMAT_ERROR"))
        assertTrue(text.contains("Exit code: 2"))
        assertTrue(text.contains("Format errors (1)"))
        assertTrue(text.contains("- cannot parse JSON: unexpected token"))
        assertFalse(text.contains("policyGap="))
    }

    private fun issue(stableId: String, kind: String) = TraceEvidenceIssueReference(
        stableId = stableId,
        kind = kind,
        message = "requires review",
        priority = 10
    )
}
