package com.qvlx.requirements

import com.qvlx.traceevidence.TraceEvidenceMatrixRow
import java.nio.file.Path
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class CiEvidenceNavigationTest {
    @Test
    fun `RustMarker accepts portable repository separators`() {
        val parsed = CiEvidenceNavigation.parseStableId("RustMarker:src\\flight\\engine.rs:42:definition")

        assertEquals(
            ArtifactStableId.RustMarker("src/flight/engine.rs", 42, "definition"),
            parsed
        )
    }

    @Test
    fun `CppMarker accepts portable repository separators`() {
        val parsed = CiEvidenceNavigation.parseStableId("CppMarker:src\\flight\\engine.cpp:42:definition")

        assertEquals(
            ArtifactStableId.CppMarker("src/flight/engine.cpp", 42, "definition"),
            parsed
        )
    }

    @Test
    fun `CppMarker rejects unsafe paths and malformed lines`() {
        assertTrue(
            CiEvidenceNavigation.parseStableId("CppMarker:../outside.cpp:4:function")
                is ArtifactStableId.Malformed
        )
        assertTrue(
            CiEvidenceNavigation.parseStableId("CppMarker:src/main.cpp:0:function")
                is ArtifactStableId.Malformed
        )
        assertTrue(
            CiEvidenceNavigation.parseStableId("CppMarker:src/main.cpp:not-a-line:function")
                is ArtifactStableId.Malformed
        )
    }

    @Test
    fun `RustMarker rejects malformed traversal absolute and zero line locations`() {
        assertTrue(
            CiEvidenceNavigation.parseStableId("RustMarker:../outside.rs:4:function")
                is ArtifactStableId.Malformed
        )
        assertTrue(
            CiEvidenceNavigation.parseStableId("RustMarker:/outside.rs:4:function")
                is ArtifactStableId.Malformed
        )
        assertTrue(
            CiEvidenceNavigation.parseStableId("RustMarker:C:\\outside.rs:4:function")
                is ArtifactStableId.Malformed
        )
        assertTrue(
            CiEvidenceNavigation.parseStableId("RustMarker:src/main.rs:0:function")
                is ArtifactStableId.Malformed
        )
        assertTrue(
            CiEvidenceNavigation.parseStableId("RustMarker:src/main.rs:not-a-line:function")
                is ArtifactStableId.Malformed
        )
        assertTrue(
            CiEvidenceNavigation.parseStableId("RustMarker:src/main.rs:4")
                is ArtifactStableId.Malformed
        )
    }

    @Test
    fun `Java style stable IDs produce explicit unsupported results`() {
        val parsed = CiEvidenceNavigation.parseStableId("Method:com.example.Service.run()")

        assertTrue(parsed is ArtifactStableId.Unsupported)
        assertTrue((parsed as ArtifactStableId.Unsupported).message.contains("Language symbol stable ID"))
    }

    @Test
    fun `Rust symbol stable IDs from Trace Workspace exports produce explicit unsupported results`() {
        val parsed = CiEvidenceNavigation.parseStableId("Function:flight_demo::calculate_altitude")

        assertTrue(parsed is ArtifactStableId.Unsupported)
        assertTrue((parsed as ArtifactStableId.Unsupported).message.contains("Rust symbol stable ID 'Function'"))
    }

    @Test
    fun `relative containment normalizes separators and rejects escape attempts`() {
        val root = Path.of("C:\\work\\rustcfs").toAbsolutePath().normalize()

        assertEquals(
            root.resolve("src").resolve("lib.rs"),
            CiEvidenceNavigation.resolveContainedPath(root, "src\\lib.rs")
        )
        assertNull(CiEvidenceNavigation.resolveContainedPath(root, "..\\other\\lib.rs"))
        assertNull(CiEvidenceNavigation.resolveContainedPath(root, "C:\\other\\lib.rs"))
        assertFalse(CiEvidenceNavigation.isSourceLineInRange(0, 10))
        assertFalse(CiEvidenceNavigation.isSourceLineInRange(11, 10))
        assertTrue(CiEvidenceNavigation.isSourceLineInRange(10, 10))
    }

    @Test
    fun `external links accept only credential free http links`() {
        assertEquals(
            listOf("https://example.test/REQ-1"),
            CiEvidenceNavigation.safeExternalLinks(listOf(
                "https://example.test/REQ-1",
                "file:///private/REQ-1",
                "https://user:password@example.test/REQ-2",
                "javascript:alert(1)"
            ))
        )
    }

    @Test
    fun `requirement matrix rendering is deterministic and copyable`() {
        val text = CiEvidenceLogic.renderRequirementMatrix(listOf(
            matrixRow(
                "REQ-B",
                links = listOf("https://example.test/B"),
                implementations = listOf("RustMarker:src/b.rs:8:impl")
            ),
            matrixRow(
                "REQ-A",
                links = listOf("https://example.test/Z", "https://example.test/A"),
                implementations = listOf("RustMarker:src/z.rs:9:impl", "RustMarker:src/a.rs:2:impl")
            )
        ))

        val lines = text.lines()
        assertEquals("Requirement matrix (2)", lines[0])
        assertTrue(lines[1].startsWith("- REQ-A | external links: https://example.test/A, https://example.test/Z"))
        assertTrue(lines[1].endsWith(
            "implementation IDs: RustMarker:src/a.rs:2:impl, RustMarker:src/z.rs:9:impl"
        ))
        assertTrue(lines[2].startsWith("- REQ-B |"))
    }

    private fun matrixRow(
        requirementId: String,
        links: List<String>,
        implementations: List<String>
    ) = TraceEvidenceMatrixRow(
        requirementId = requirementId,
        implementationIds = implementations,
        classifications = emptyList(),
        invalidClassifications = emptyList(),
        externalLinks = links,
        state = "Linked for review",
        externallyLinked = links.isNotEmpty(),
        classificationConflict = false
    )
}
