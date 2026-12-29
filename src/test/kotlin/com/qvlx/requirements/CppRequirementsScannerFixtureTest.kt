package com.qvlx.requirements

import com.intellij.codeInspection.InspectionManager
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.testFramework.PsiTestUtil
import com.intellij.testFramework.fixtures.CodeInsightTestFixture
import com.intellij.testFramework.fixtures.IdeaTestFixtureFactory
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/** Runs in a Java-only test IDE; production C/C++ scanning must use source text only. */
class CppRequirementsScannerFixtureTest {
    private lateinit var fixture: CodeInsightTestFixture

    @BeforeEach
    fun setUp() {
        val factory = IdeaTestFixtureFactory.getFixtureFactory()
        fixture = factory.createCodeInsightFixture(
            factory.createLightFixtureBuilder("QVLxCppTraceTest").fixture
        )
        fixture.setUp()
        RequirementsComplianceSettings.getInstance(fixture.project).update(
            "DO178C",
            customLabels = "",
            jiraBaseUrl = "https://qvlx.atlassian.net",
            requireClassification = false,
            requireExternalLink = false,
            requireDescription = false
        )
        fixture.addFileToProject(
            "src/engine.hpp",
            """
            namespace flight {
            /// @requirements("QVLX-SRS-035", classification = "A")
            class Engine {
            public:
                /// @requirements("KAN-9", classification = "B")
                void start(int mode);
                static void launch();
            private:
                void reset();
                static const int LIMIT = 3;
            };
            }
            """.trimIndent()
        )
        fixture.addFileToProject(
            "src/engine.cpp",
            """
            #include "engine.hpp"
            namespace flight {
            void Engine::start(int mode) { (void)mode; }
            /// @requirements("QVLX-SRS-038")
            void Engine::reset() {}
            }
            """.trimIndent()
        )
        fixture.addFileToProject("src/private.c", "static void helper(void) {}")
        fixture.addFileToProject("src/other.c", "static void helper(void) {}")
        fixture.addFileToProject("tests/engine_test.cpp", "void engine_test_case() {}")
        fixture.addFileToProject("cmake-build-debug/generated.cpp", "void generated();")
        fixture.addFileToProject(
            "src/conditions.cpp",
            "#if FEATURE_A\nvoid conditional();\n#else\nvoid conditional(int value);\n#endif"
        )
        PsiTestUtil.addSourceRoot(fixture.module, fixture.tempDirFixture.findOrCreateDir(""))
    }

    @AfterEach
    fun tearDown() {
        fixture.tearDown()
    }

    @Test
    fun `C plus plus scanning is registered only through the optional CLion descriptor`() {
        assertTrue(TraceSourceScanner.EP_NAME.extensionList.any { it is JavaRequirementsScanner })
        assertFalse(TraceSourceScanner.EP_NAME.extensionList.any { it is CppRequirementsScanner })
        assertTrue(CppRequirementsScanner().isRelevantPath("C:\\work\\src\\engine.cpp"))
        assertFalse(RequirementsScanner.isRelevantSourcePath("C:\\work\\src\\engine.cpp"))
    }

    @Test
    fun `scanner merges declarations and definitions and applies scope`() {
        val defaultScan = scan(RequirementsScanner.ScanConfig())
        val byName = defaultScan.associateBy { it.fullyQualifiedName }

        val start = byName.getValue("flight::Engine::start(int)")
        assertEquals("Method", start.elementType)
        assertEquals(listOf("KAN-9"), start.requirementIds)
        assertEquals("flight::Engine", start.parentClassName)
        assertTrue(defaultScan.any { it.fullyQualifiedName == "flight::Engine" })
        assertFalse(defaultScan.any { it.fullyQualifiedName.endsWith("reset()") })
        assertFalse(defaultScan.any { it.fullyQualifiedName.endsWith("helper()") })
        assertFalse(defaultScan.any { it.elementName.contains("engine_test_case") })
        assertFalse(defaultScan.any { it.elementName.contains("generated") })
        assertFalse(defaultScan.any { it.elementName == "flight::Engine::LIMIT" })
        assertTrue(defaultScan.any { it.fullyQualifiedName == "flight::Engine::launch()" })
        assertEquals(
            2,
            defaultScan.count { it.elementName.startsWith("conditional(") }
        )
    }

    @Test
    fun `full scope includes private variables and tests`() {
        val names = scan(
            RequirementsScanner.ScanConfig(
                includePrivateMethods = true,
                includeTestClasses = true,
                includeFields = true
            )
        ).map { it.fullyQualifiedName }

        assertTrue(names.any { it.endsWith("helper()") }, names.toString())
        assertTrue(names.any { it.endsWith("engine_test_case()") }, names.toString())
        assertTrue(names.any { it.endsWith("Engine::LIMIT") }, names.toString())
        assertEquals(2, names.count { it.endsWith("::helper()") }, names.toString())
    }

    @Test
    fun `inspection reports malformed and policy findings and applies quick fixes`() {
        RequirementsComplianceSettings.getInstance(fixture.project).update(
            "DO178C",
            customLabels = "",
            jiraBaseUrl = "",
            requireClassification = true,
            requireExternalLink = false,
            requireDescription = true
        )
        val file = fixture.addFileToProject(
            "src/check.cpp",
            """
            /// @requirements("QVLX-SRS-037", classification = "ZZ")
            void check();

            /// @requirements("QVLX-SRS-999")
            namespace misplaced {}
            """.trimIndent()
        )

        val descriptors = ReadAction.compute<Array<ProblemDescriptor>, RuntimeException> {
            CppRequirementsMarkerInspection().checkFile(
                file,
                InspectionManager.getInstance(fixture.project),
                true
            )
        }
        assertTrue(
            descriptors.any {
                it.descriptionTemplate.startsWith("Classification 'ZZ' is not defined")
            },
            descriptors.map { it.descriptionTemplate }.toString()
        )
        assertTrue(
            descriptors.any { it.descriptionTemplate.contains("implementation rationale") }
        )
        assertTrue(
            descriptors.any { it.descriptionTemplate.contains("not attached") }
        )

        val rationale = descriptors.flatMap {
            it.fixes.orEmpty().filter { fix ->
                fix.name == "Add implementation rationale placeholder"
            }.map { fix -> it to fix }
        }.first()
        WriteCommandAction.runWriteCommandAction(fixture.project) {
            rationale.second.applyFix(fixture.project, rationale.first)
        }
        assertTrue(ReadAction.compute<String, RuntimeException> { file.text }.contains("description = "))
    }

    @Test
    fun `inspection warns when declaration and definition are both marked`() {
        val header = fixture.addFileToProject(
            "src/duplicate.hpp",
            "/// @requirements(\"QVLX-SRS-038\")\nvoid duplicate();"
        )
        fixture.addFileToProject(
            "src/duplicate.cpp",
            "/// @requirements(\"QVLX-SRS-038\")\nvoid duplicate() {}"
        )

        val descriptors = ReadAction.compute<Array<ProblemDescriptor>, RuntimeException> {
            CppRequirementsMarkerInspection().checkFile(
                header,
                InspectionManager.getInstance(fixture.project),
                true
            )
        }
        assertTrue(
            descriptors.any { it.descriptionTemplate.contains("Only one C/C++ declaration or definition") },
            descriptors.map { it.descriptionTemplate }.toString()
        )
    }

    private fun scan(config: RequirementsScanner.ScanConfig) =
        ReadAction.compute<List<RequirementsScanner.CodeElementInfo>, RuntimeException> {
            CppRequirementsScanner().scan(fixture.project, config)
        }
}
