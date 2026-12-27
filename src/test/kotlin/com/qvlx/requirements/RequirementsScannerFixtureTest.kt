package com.qvlx.requirements

import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.wm.ToolWindowEP
import com.intellij.psi.PsiJavaFile
import com.intellij.testFramework.PsiTestUtil
import com.intellij.testFramework.fixtures.CodeInsightTestFixture
import com.intellij.testFramework.fixtures.IdeaTestFixtureFactory
import com.intellij.util.xmlb.XmlSerializer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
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

    @Test
    fun `inspection quick fix preserves the annotation structure`() {
        RequirementsComplianceSettings.getInstance(fixture.project).update(
            "DO178C",
            customLabels = "",
            jiraBaseUrl = "",
            requireClassification = false,
            requireExternalLink = false,
            requireDescription = true
        )
        fixture.addFileToProject(
            "src/QuickFixTarget.java",
            """
            import com.qvlx.requirements.Requirements;

            class QuickFixTarget {
                @Requirements(
                    value = "REQ-1",
                    classification = "A"
                )
                void run() {}
            }
            """.trimIndent()
        )
        fixture.configureFromTempProjectFile("src/QuickFixTarget.java")
        fixture.enableInspections(RequirementsAnnotationInspection())
        ApplicationManager.getApplication().invokeAndWait {
            fixture.editor.caretModel.moveToOffset(
                fixture.file.text.indexOf("@Requirements") + 1
            )
        }
        fixture.doHighlighting()

        val intention = fixture.findSingleIntention("Add implementation rationale placeholder")
        fixture.launchAction(intention)

        val updated = fixture.file.text
        assertTrue(updated.contains("value = \"REQ-1\""))
        assertTrue(updated.contains("classification = \"A\""))
        assertTrue(
            updated.contains(
                "description = " +
                    "\"TODO: explain how this implementation satisfies the requirement\""
            ),
            updated
        )
        assertTrue(updated.contains("void run() {}"))
    }

    @Test
    fun `settings state round trips through IntelliJ XML persistence`() {
        val settings = RequirementsComplianceSettings.getInstance(fixture.project)
        settings.update(
            "ISO14971",
            customLabels = "Low, Medium, High",
            jiraBaseUrl = "https://qvlx.atlassian.net",
            requireClassification = true,
            requireExternalLink = true,
            requireDescription = true
        )

        val xml = XmlSerializer.serialize(settings.getState())
        val restoredState = XmlSerializer.deserialize(
            xml,
            RequirementsComplianceSettings.State::class.java
        )
        val restored = RequirementsComplianceSettings()
        restored.loadState(restoredState)

        assertEquals("ISO14971", restored.frameworkId())
        assertEquals("Low, Medium, High", restored.customLabelsFor("ISO14971"))
        assertEquals("https://qvlx.atlassian.net", restored.jiraBaseUrl())
        assertTrue(restored.requireClassification())
        assertTrue(restored.requireExternalLink())
        assertTrue(restored.requireDescription())
    }

    @Test
    fun `QVLx Trace tool window is registered`() {
        val registration = ToolWindowEP.EP_NAME.extensionList.singleOrNull {
            it.id == QvlxBrand.TOOL_WINDOW_TITLE
        }

        assertNotNull(registration)
        assertEquals(
            RequirementsToolWindowFactory::class.qualifiedName,
            registration?.factoryClass
        )
    }

    @Test
    fun `gutter click always opens QVLx Trace when Jira links are present`() {
        val file = fixture.addFileToProject(
            "src/LinkedTrace.java",
            """
            import com.qvlx.requirements.Requirements;

            class LinkedTrace {
                @Requirements(
                    value = "QVLX-SRS-001",
                    jiraUrls = "https://qvlx.atlassian.net/browse/KAN-9",
                    classification = "A"
                )
                void linked() {}
            }
            """.trimIndent()
        ) as PsiJavaFile
        ReadAction.run<RuntimeException> {
            val identifier = requireNotNull(
                file.classes.single().methods.single { it.name == "linked" }.nameIdentifier
            )
            val marker = requireNotNull(
                RequirementsLineMarkerProvider().getLineMarkerInfo(identifier)
            )

            assertTrue(marker.navigationHandler is RequirementsTableNavigationHandler)
            assertTrue(marker.lineMarkerTooltip?.contains("Click to open QVLx Trace") == true)
        }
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
