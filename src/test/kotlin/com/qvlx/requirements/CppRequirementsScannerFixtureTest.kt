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
        fixture.addFileToProject(
            "src/constants_a.cpp",
            "const int file_constant = 1;\nextern const int shared_constant = 2;"
        )
        fixture.addFileToProject(
            "src/constants_b.cpp",
            "const int file_constant = 3;\nextern const int shared_constant = 4;"
        )
        fixture.addFileToProject(
            "src/reconciled.cpp",
            """
            extern const int reconciled_constant;
            /// @requirements("QVLX-SRS-040")
            const int reconciled_constant = 5;
            """.trimIndent()
        )
        fixture.addFileToProject("src/extern_only.cpp", "extern const int isolated_collision;")
        fixture.addFileToProject("src/internal_collision.cpp", "const int isolated_collision = 7;")
        fixture.addFileToProject("src/constants_a.c", "const int c_external = 1;")
        fixture.addFileToProject("src/constants_b.c", "const int c_external = 2;")
        fixture.addFileToProject("src/constants_a.i", "const int preprocessed_c = 1;")
        fixture.addFileToProject("src/constants_b.i", "const int preprocessed_c = 2;")
        fixture.addFileToProject("src/constants_a.m", "const int objc_c = 1;")
        fixture.addFileToProject("src/constants_b.m", "const int objc_c = 2;")
        fixture.addFileToProject("src/constants_a.ii", "const int preprocessed_cpp = 1;")
        fixture.addFileToProject("src/constants_b.ii", "const int preprocessed_cpp = 2;")
        fixture.addFileToProject("src/constants_a.mm", "const int objc_cpp = 1;")
        fixture.addFileToProject("src/constants_b.mm", "const int objc_cpp = 2;")
        fixture.addFileToProject("tests/engine_test.cpp", "void engine_test_case() {}")
        fixture.addFileToProject("cmake-build-debug/generated.cpp", "void generated();")
        fixture.addFileToProject(
            "src/conditions.cpp",
            "#if FEATURE_A\nvoid conditional();\n#else\nvoid conditional(int value);\n#endif"
        )
        fixture.addFileToProject(
            "src/condition_suffix.cpp",
            "#if FEATURE_B\nvoid duplicated_condition();\n#else\nvoid duplicated_condition();\n#endif"
        )
        fixture.addFileToProject(
            "src/condition_scope.cpp",
            """
            #if FEATURE_PUBLIC
            class ScopeOwner {
                public: void scoped_condition();
            };
            #else
            class ScopeOwner {
                private: void scoped_condition();
            };
            #endif
            """.trimIndent()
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
    fun `scanner identities distinguish internal constants across files`() {
        val elements = scan(
            RequirementsScanner.ScanConfig(
                includePrivateMethods = true,
                includeFields = true
            )
        )

        assertEquals(
            2,
            elements.count { it.fullyQualifiedName.endsWith("::file_constant") },
            elements.map { it.fullyQualifiedName }.toString()
        )
        assertEquals(
            1,
            elements.count { it.fullyQualifiedName == "shared_constant" },
            elements.map { it.fullyQualifiedName }.toString()
        )
        assertEquals(
            1,
            elements.count { it.fullyQualifiedName == "c_external" },
            elements.map { it.fullyQualifiedName }.toString()
        )
        listOf("preprocessed_c", "objc_c").forEach { name ->
            assertEquals(
                1,
                elements.count { it.fullyQualifiedName == name },
                elements.map { it.fullyQualifiedName }.toString()
            )
        }
        listOf("preprocessed_cpp", "objc_cpp").forEach { name ->
            assertEquals(
                2,
                elements.count { it.fullyQualifiedName.endsWith("::$name") },
                elements.map { it.fullyQualifiedName }.toString()
            )
        }
    }

    @Test
    fun `external declaration reconciles with marked Cpp definition`() {
        val elements = scan(
            RequirementsScanner.ScanConfig(
                includePrivateMethods = true,
                includeFields = true
            )
        )
        val reconciled = elements.single {
            it.fullyQualifiedName == "reconciled_constant"
        }

        assertTrue(reconciled.hasRequirements)
        assertEquals(listOf("QVLX-SRS-040"), reconciled.requirementIds)
    }

    @Test
    fun `external declaration in another file does not merge internal constant`() {
        val elements = scan(
            RequirementsScanner.ScanConfig(
                includePrivateMethods = true,
                includeFields = true
            )
        )
        val collision = elements.filter { it.elementName == "isolated_collision" }

        assertEquals(2, collision.size, elements.map { it.fullyQualifiedName }.toString())
        assertTrue(collision.any { it.fullyQualifiedName == "isolated_collision" })
        assertTrue(collision.any {
            it.fullyQualifiedName.endsWith("src/internal_collision.cpp::isolated_collision")
        })
    }

    @Test
    fun `header and definition clicks resolve same merged identity`() {
        val header = requireNotNull(
            fixture.tempDirFixture.findOrCreateDir("src").findChild("engine.hpp")
        )
        val definition = requireNotNull(
            fixture.tempDirFixture.findOrCreateDir("src").findChild("engine.cpp")
        )
        val identities = ReadAction.compute<List<String?>, RuntimeException> {
            listOf(header, definition).map { file ->
                val psiFile = requireNotNull(fixture.psiManager.findFile(file))
                val start = CppTraceFiles.analysis(psiFile).items.single { it.name == "start" }
                CppRequirementsScanner.scannedIdentity(
                    fixture.project,
                    file,
                    start,
                    RequirementsScanner.ScanConfig()
                )
            }
        }

        assertEquals(
            listOf("flight::Engine::start(int)", "flight::Engine::start(int)"),
            identities
        )
    }

    @Test
    fun `scanned identity matches suffixed source occurrence`() {
        val file = requireNotNull(
            fixture.tempDirFixture.findOrCreateDir("src").findChild("condition_suffix.cpp")
        )
        val identity = ReadAction.compute<String?, RuntimeException> {
            val psiFile = requireNotNull(fixture.psiManager.findFile(file))
            val item = CppTraceFiles.analysis(psiFile).items.first {
                it.name == "duplicated_condition"
            }
            CppRequirementsScanner.scannedIdentity(fixture.project, file, item, RequirementsScanner.ScanConfig())
        }

        assertEquals("duplicated_condition() [#if (FEATURE_B)]", identity)
    }

    @Test
    fun `scanned identity is stable when private scope is toggled`() {
        val file = requireNotNull(
            fixture.tempDirFixture.findOrCreateDir("src").findChild("condition_scope.cpp")
        )
        val identities = ReadAction.compute<Pair<String?, String?>, RuntimeException> {
            val psiFile = requireNotNull(fixture.psiManager.findFile(file))
            val item = CppTraceFiles.analysis(psiFile).items.first {
                it.name == "scoped_condition" && it.isPublic
            }
            CppRequirementsScanner.scannedIdentity(
                fixture.project,
                file,
                item,
                RequirementsScanner.ScanConfig()
            ) to CppRequirementsScanner.scannedIdentity(
                fixture.project,
                file,
                item,
                RequirementsScanner.ScanConfig(includePrivateMethods = true)
            )
        }

        assertEquals(
            "ScopeOwner::scoped_condition() [#if (FEATURE_PUBLIC)]",
            identities.first
        )
        assertEquals(identities.first, identities.second)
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
