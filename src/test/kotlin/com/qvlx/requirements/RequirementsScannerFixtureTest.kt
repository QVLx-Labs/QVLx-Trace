package com.qvlx.requirements

import com.intellij.openapi.application.ReadAction
import com.intellij.testFramework.PsiTestUtil
import com.intellij.testFramework.fixtures.CodeInsightTestFixture
import com.intellij.testFramework.fixtures.IdeaTestFixtureFactory
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class RequirementsScannerFixtureTest {
    private lateinit var fixture: CodeInsightTestFixture

    @BeforeEach
    fun setUp() {
        val factory = IdeaTestFixtureFactory.getFixtureFactory()
        val projectFixture = factory.createLightFixtureBuilder("QVLxTraceTest").fixture
        fixture = factory.createCodeInsightFixture(projectFixture)
        fixture.setUp()

        fixture.addFileToProject(
            "src/com/qvlx/requirements/Requirements.java",
            """
            package com.qvlx.requirements;

            import java.lang.annotation.ElementType;
            import java.lang.annotation.Retention;
            import java.lang.annotation.RetentionPolicy;
            import java.lang.annotation.Target;

            @Retention(RetentionPolicy.RUNTIME)
            @Target({ElementType.TYPE, ElementType.METHOD, ElementType.FIELD, ElementType.CONSTRUCTOR})
            public @interface Requirements {
                String[] value() default {};
                String[] jiraUrls() default {};
                String description() default "";
                String classification() default "";
                @Deprecated String level() default "";
            }
            """.trimIndent()
        )
        PsiTestUtil.addSourceRoot(
            fixture.module,
            fixture.tempDirFixture.findOrCreateDir("src")
        )
    }

    @AfterEach
    fun tearDown() {
        fixture.tearDown()
    }

    @Test
    fun `scanner extracts annotations and honors member scope`() {
        fixture.addFileToProject(
            "src/com/example/FlightController.java",
            """
            package com.example;

            import com.qvlx.requirements.Requirements;

            public class FlightController {
                @Requirements(
                    value = {"REQ-1", "REQ-2"},
                    jiraUrls = "  https://jira.example.com/browse/REQ-1  ",
                    description = "Implements the reviewed control requirement",
                    classification = "A"
                )
                public void run() {}

                @Requirements(value = "REQ-PRIVATE")
                private void hidden() {}

                @Requirements(value = "REQ-FIELD")
                private String state;
            }
            """.trimIndent()
        )

        val defaultScan = scan()
        val run = defaultScan.singleOrNull {
            it.fullyQualifiedName == "com.example.FlightController.run()"
        } ?: error("Scanner entries: ${defaultScan.map { it.fullyQualifiedName }}")

        assertEquals(listOf("REQ-1", "REQ-2"), run.requirementIds)
        assertEquals(
            listOf("https://jira.example.com/browse/REQ-1"),
            run.jiraUrls
        )
        assertEquals("A", run.level)
        assertEquals("Implements the reviewed control requirement", run.description)
        assertFalse(defaultScan.any { it.elementName == "FlightController.hidden()" })
        assertFalse(defaultScan.any { it.elementName == "FlightController.state" })

        val completeScan = scan(includePrivate = true, includeFields = true)
        assertTrue(completeScan.any { it.elementName == "FlightController.hidden()" })
        assertTrue(completeScan.any { it.elementName == "FlightController.state" })
    }

    @Test
    fun `scanner recognizes each supported annotation namespace`() {
        addLegacyAnnotation(
            "src/io/github/stashakkori/requirements/Requirements.java",
            "io.github.stashakkori.requirements"
        )
        addLegacyAnnotation(
            "src/org/example/requirements/Requirements.java",
            "org.example.requirements"
        )
        fixture.addFileToProject(
            "src/com/example/LegacyTraces.java",
            """
            package com.example;

            public class LegacyTraces {
                @io.github.stashakkori.requirements.Requirements(value = "REQ-OLD", level = "B")
                public void previous() {}

                @org.example.requirements.Requirements(value = "REQ-LEGACY")
                public void legacy() {}
            }
            """.trimIndent()
        )

        val scan = scan()

        assertEquals(
            listOf("REQ-LEGACY"),
            scan.singleOrNull { it.elementName == "LegacyTraces.legacy()" }
                ?.requirementIds
                ?: error("Scanner entries: ${scan.map { it.fullyQualifiedName }}")
        )
        val previous = scan.singleOrNull { it.elementName == "LegacyTraces.previous()" }
            ?: error("Scanner entries: ${scan.map { it.fullyQualifiedName }}")
        assertEquals(listOf("REQ-OLD"), previous.requirementIds)
        assertEquals("B", previous.level)
    }

    @Test
    fun `inspection reports invalid and policy missing annotation evidence`() {
        RequirementsComplianceSettings.getInstance(fixture.project).update(
            "DO178C",
            customLabels = "",
            jiraBaseUrl = "",
            requireClassification = true,
            requireExternalLink = true,
            requireDescription = true
        )
        fixture.addFileToProject(
            "src/InvalidRequirement.java",
            """
            import com.qvlx.requirements.Requirements;

            class InvalidRequirement {
                @Requirements(value = "REQ-1", classification = "ZZ")
                void run() {}
            }
            """.trimIndent()
        )
        fixture.configureFromTempProjectFile("src/InvalidRequirement.java")
        fixture.enableInspections(RequirementsAnnotationInspection())

        val problems = fixture.doHighlighting().mapNotNull { it.description }

        assertTrue(problems.any { it.contains("Classification 'ZZ' is not defined") })
        assertTrue(problems.any { it.contains("valid external requirement link is required") })
        assertTrue(problems.any { it.contains("implementation rationale is required") })
    }

    private fun scan(
        includePrivate: Boolean = false,
        includeFields: Boolean = false
    ): List<RequirementsScanner.CodeElementInfo> =
        ReadAction.compute<List<RequirementsScanner.CodeElementInfo>, RuntimeException> {
            RequirementsScanner.scanProject(
                fixture.project,
                RequirementsScanner.ScanConfig(
                    includePrivateMethods = includePrivate,
                    includeTestClasses = false,
                    includeFields = includeFields,
                    includeInnerClasses = true
                )
            )
        }

    private fun addLegacyAnnotation(path: String, packageName: String) {
        fixture.addFileToProject(
            path,
            """
            package $packageName;

            public @interface Requirements {
                String[] value() default {};
                String[] jiraUrls() default {};
                String description() default "";
                String classification() default "";
                @Deprecated String level() default "";
            }
            """.trimIndent()
        )
    }
}
