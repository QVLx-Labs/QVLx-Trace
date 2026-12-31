package com.qvlx.requirements

import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.wm.ToolWindowEP
import com.intellij.psi.PsiJavaFile
import com.intellij.psi.PsiMethod
import com.intellij.psi.util.PsiTreeUtil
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
        ReadAction.run<RuntimeException> {
            val range = requireNotNull(RequirementsScanner.liveNavigationRange(run))
            assertEquals(run.psiElement.textRange, range)
            assertTrue(range.substring(run.psiElement.containingFile.text).startsWith("@Requirements("))
        }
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
    fun `scanner keeps ordinary generated and dollar-named declarations`() {
        fixture.addFileToProject(
            "src/com/example/generated/GeneratedReport.java",
            """
            package com.example.generated;

            import com.qvlx.requirements.Requirements;

            public class GeneratedReport {
                @Requirements("REQ-VALUES")
                public void values() {}

                @Requirements("REQ-VALUE")
                public static String valueOf(int value) { return Integer.toString(value); }

                @Requirements("REQ-ACCESS")
                public static void access${'$'}bridge() {}

                public void cash${'$'}flow() {}
            }
            """.trimIndent()
        )
        fixture.addFileToProject(
            "src/com/example/generated/MachineGenerated.java",
            """
            package com.example.generated;

            @javax.annotation.processing.Generated("fixture")
            public class MachineGenerated {
                public void omitted() {}
            }
            """.trimIndent()
        )
        fixture.addFileToProject(
            "src/com/example/generated/JakartaGenerated.java",
            """
            package com.example.generated;

            @jakarta.annotation.Generated("fixture")
            public class JakartaGenerated {
                public void omitted() {}
            }
            """.trimIndent()
        )

        val entries = scan()

        assertTrue(entries.any { it.fullyQualifiedName == "com.example.generated.GeneratedReport" })
        assertTrue(
            setOf(
                "com.example.generated.GeneratedReport.values()",
                "com.example.generated.GeneratedReport.valueOf(int)",
                "com.example.generated.GeneratedReport.access${'$'}bridge()",
                "com.example.generated.GeneratedReport.cash${'$'}flow()"
            ).all { name -> entries.any { it.fullyQualifiedName == name } },
            entries.map { it.fullyQualifiedName }.toString()
        )
        assertFalse(
            entries.any { it.fullyQualifiedName.startsWith("com.example.generated.MachineGenerated") },
            entries.map { it.fullyQualifiedName }.toString()
        )
        assertFalse(
            entries.any { it.fullyQualifiedName.startsWith("com.example.generated.JakartaGenerated") },
            entries.map { it.fullyQualifiedName }.toString()
        )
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

    @Test
    fun `gutters cover constructors interfaces and annotation declarations`() {
        val constructors = fixture.addFileToProject(
            "src/com/qvlx/demo/Constructed.java",
            """
            package com.qvlx.demo;

            import com.qvlx.requirements.Requirements;

            public class Constructed {
                @Requirements(
                    value = "REQ-CTOR",
                    jiraUrls = "https://qvlx.atlassian.net/browse/REQ-CTOR"
                )
                public Constructed() {}

                public void execute() {}
            }
            """.trimIndent()
        ) as PsiJavaFile
        val contract = fixture.addFileToProject(
            "src/com/qvlx/demo/Contract.java",
            """
            package com.qvlx.demo;

            import com.qvlx.requirements.Requirements;

            @Requirements("REQ-CONTRACT")
            public interface Contract {
                void execute();
            }
            """.trimIndent()
        ) as PsiJavaFile
        val policy = fixture.addFileToProject(
            "src/com/qvlx/demo/Policy.java",
            """
            package com.qvlx.demo;

            public @interface Policy {
                String code();
            }
            """.trimIndent()
        ) as PsiJavaFile
        val rows = scan().associateBy { it.fullyQualifiedName }

        ReadAction.run<RuntimeException> {
            val constructed = constructors.classes.single()
            val constructorMarker = markerTarget(requireNotNull(constructed.constructors.single().nameIdentifier))
            val classMarker = requireNotNull(
                RequirementsLineMarkerProvider().getLineMarkerInfo(requireNotNull(constructed.nameIdentifier))
            )
            assertEquals("com.qvlx.demo.Constructed.Constructed()", constructorMarker)
            assertTrue(
                classMarker.lineMarkerTooltip?.contains("(Aggregate from 2 methods)") == true,
                classMarker.lineMarkerTooltip
            )

            val contractClass = contract.classes.single()
            assertEquals(
                "com.qvlx.demo.Contract",
                markerTarget(requireNotNull(contractClass.nameIdentifier))
            )
            assertEquals(
                "com.qvlx.demo.Contract.execute()",
                markerTarget(requireNotNull(contractClass.methods.single().nameIdentifier))
            )

            val policyClass = policy.classes.single()
            assertEquals(
                "com.qvlx.demo.Policy",
                markerTarget(requireNotNull(policyClass.nameIdentifier))
            )
            assertEquals(
                "com.qvlx.demo.Policy.code()",
                markerTarget(requireNotNull(policyClass.methods.single().nameIdentifier))
            )
        }
        assertTrue(rows.containsKey("com.qvlx.demo.Constructed.Constructed()"))
        assertTrue(rows.containsKey("com.qvlx.demo.Contract"))
        assertTrue(rows.containsKey("com.qvlx.demo.Policy"))
    }

    @Test
    fun `local and anonymous classes use javac binary names in scans and gutters`() {
        val file = fixture.addFileToProject(
            "src/com/qvlx/demo/LocalProbe.java",
            """
            package com.qvlx.demo;

            import com.qvlx.requirements.Requirements;

            public class LocalProbe {
                public void outer() {
                    Runnable first = new Runnable() {
                        @Requirements("QVLX-SRS-042")
                        public void run() {}
                    };
                    class Local {
                        @Requirements("QVLX-SRS-040")
                        public int local() { return 5; }
                    }
                    Runnable second = new Runnable() {
                        public void run() {
                            Runnable nested = new Runnable() { public void run() {} };
                        }
                    };
                }
            }
            """.trimIndent()
        )
        val rows = scan().filter { it.fullyQualifiedName.startsWith("com.qvlx.demo.") }.associateBy { it.fullyQualifiedName }

        assertEquals(
            setOf(
                "com.qvlx.demo.LocalProbe", "com.qvlx.demo.LocalProbe.outer()",
                "com.qvlx.demo.LocalProbe\$1.run()", "com.qvlx.demo.LocalProbe\$1Local",
                "com.qvlx.demo.LocalProbe\$1Local.local()", "com.qvlx.demo.LocalProbe\$2.run()",
                "com.qvlx.demo.LocalProbe\$2\$1.run()"
            ),
            rows.keys
        )
        val anonymous = rows.getValue("com.qvlx.demo.LocalProbe\$1.run()")
        assertEquals(listOf("QVLX-SRS-042"), anonymous.requirementIds)
        assertEquals("LocalProbe\$1.run()", anonymous.elementName)
        assertEquals("com.qvlx.demo.LocalProbe\$1", anonymous.parentClassName)
        assertEquals(listOf("QVLX-SRS-040"), rows.getValue("com.qvlx.demo.LocalProbe\$1Local.local()").requirementIds)

        val gutterTargets = ReadAction.compute<List<String>, RuntimeException> {
            PsiTreeUtil.findChildrenOfType(file, PsiMethod::class.java).map { method ->
                val marker = requireNotNull(RequirementsLineMarkerProvider().getLineMarkerInfo(requireNotNull(method.nameIdentifier)))
                val handler = marker.navigationHandler as RequirementsTableNavigationHandler
                handler.javaClass.getDeclaredField("elementName").apply { isAccessible = true }.get(handler) as String
            }
        }
        assertEquals(5, gutterTargets.size)
        assertTrue(rows.keys.containsAll(gutterTargets), gutterTargets.toString())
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

    private fun markerTarget(identifier: com.intellij.psi.PsiIdentifier): String {
        val marker = requireNotNull(RequirementsLineMarkerProvider().getLineMarkerInfo(identifier))
        val handler = marker.navigationHandler as RequirementsTableNavigationHandler
        return handler.javaClass.getDeclaredField("elementName")
            .apply { isAccessible = true }
            .get(handler) as String
    }
}
