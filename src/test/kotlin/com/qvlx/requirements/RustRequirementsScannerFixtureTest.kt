package com.qvlx.requirements

import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.codeInspection.InspectionManager
import com.intellij.codeInspection.LocalQuickFix
import com.intellij.lang.injection.InjectedLanguageManager
import com.intellij.lang.injection.MultiHostInjector
import com.intellij.lang.injection.MultiHostRegistrar
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.fileTypes.PlainTextLanguage
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiLanguageInjectionHost
import com.intellij.psi.PsiLiteralExpression
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.PsiTestUtil
import com.intellij.testFramework.fixtures.CodeInsightTestFixture
import com.intellij.testFramework.fixtures.IdeaTestFixtureFactory
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Runs against a Java-only test IDE, where `.rs` files are plain text; the Rust
 * scanner must not depend on Rust PSI.
 */
class RustRequirementsScannerFixtureTest {
    private lateinit var fixture: CodeInsightTestFixture

    @BeforeEach
    fun setUp() {
        val factory = IdeaTestFixtureFactory.getFixtureFactory()
        fixture = factory.createCodeInsightFixture(factory.createLightFixtureBuilder("QVLxRustTraceTest").fixture)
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
            "Cargo.toml",
            """
            [package]
            name = "flight-demo"
            version = "0.1.0"
            """.trimIndent()
        )
        fixture.addFileToProject(
            "src/lib.rs",
            """
            pub mod flight;

            #[requirements(value = ["QVLX-SRS-001", "KAN-9"], classification = "Level A", description = "Barometric model")]
            pub fn calculate_altitude() -> f64 { 0.0 }

            fn private_helper() {}

            #[cfg(unix)]
            pub fn platform() {}

            #[cfg(windows)]
            pub fn platform() {}

            #[cfg(target_os = "linux")]
            #[requirements("QVLX-SRS-VISIBILITY")]
            pub fn shared_visibility() {}

            #[cfg(target_os = "windows")]
            fn shared_visibility() {}

            pub const LIMIT: u8 = 3;
            """.trimIndent()
        )
        fixture.addFileToProject(
            "src/flight/engine.rs",
            """
            /// @requirements("QVLX-SRS-002", jira_urls = "https://qvlx.atlassian.net/browse/KAN-8")
            pub struct Engine;

            impl Engine {
                pub fn start(&self) {}
            }
            """.trimIndent()
        )
        fixture.addFileToProject("tests/integration.rs", "pub fn integration_helper() {}")
        PsiTestUtil.addSourceRoot(fixture.module, fixture.tempDirFixture.findOrCreateDir(""))
    }

    @AfterEach
    fun tearDown() {
        fixture.tearDown()
    }

    @Test
    fun `Rust scanning is registered only through the optional Rust descriptor`() {
        val scanners = TraceSourceScanner.EP_NAME.extensionList

        assertTrue(scanners.any { it is JavaRequirementsScanner })
        assertFalse(scanners.any { it is RustRequirementsScanner })
        assertTrue(RequirementsScanner.isRelevantSourcePath("src/App.java"))
        assertFalse(RequirementsScanner.isRelevantSourcePath("src/lib.rs"))
        assertTrue(RustRequirementsScanner().isRelevantPath("C:\\work\\crate\\Cargo.toml"))
    }

    @Test
    fun `injected Rust fragments such as macro bodies are not traced`() {
        val host = fixture.addFileToProject("src/Host.java", "class Host { String s = \"pub fn __name() {}\"; }")
        InjectedLanguageManager.getInstance(fixture.project).registerMultiHostInjector(object : MultiHostInjector {
            override fun getLanguagesToInject(registrar: MultiHostRegistrar, context: PsiElement) {
                registrar.startInjecting(PlainTextLanguage.INSTANCE)
                    .addPlace(null, null, context as PsiLanguageInjectionHost, TextRange(1, context.textLength - 1))
                    .doneInjecting()
            }

            override fun elementsToInjectIn() = listOf(PsiLiteralExpression::class.java)
        }, fixture.testRootDisposable)

        ReadAction.run<RuntimeException> {
            val literal = PsiTreeUtil.findChildOfType(host, PsiLiteralExpression::class.java)!!
            val injected = InjectedLanguageManager.getInstance(fixture.project).getInjectedPsiFiles(literal)!!
                .single().first as PsiFile

            assertEquals(listOf("__name"), RustTraceParser.parse(injected.text).items.map { it.name }, injected.text)
            assertTrue(RustTraceFiles.analysis(injected).items.isEmpty())
        }
    }

    @Test
    fun `scanner reports crate paths, resolved evidence, and scope`() {
        val scan = scan(RequirementsScanner.ScanConfig())
        val byName = scan.associateBy { it.fullyQualifiedName }
        fun entry(name: String) = byName[name] ?: error("Scanner entries: ${byName.keys}")

        val altitude = entry("flight_demo::calculate_altitude")
        assertEquals("Function", altitude.elementType)
        assertEquals("calculate_altitude()", altitude.elementName)
        assertEquals(listOf("QVLX-SRS-001", "KAN-9"), altitude.requirementIds)
        assertEquals(listOf("https://qvlx.atlassian.net/browse/KAN-9"), altitude.jiraUrls)
        assertEquals(RequirementsCoverageCalculator.CoverageLevel.FULL, altitude.coverage)
        assertEquals("A", altitude.criticality.label)
        assertEquals("Barometric model", altitude.description)

        val engine = entry("flight_demo::flight::engine::Engine")
        assertEquals("Struct", engine.elementType)
        assertEquals(listOf("https://qvlx.atlassian.net/browse/KAN-8"), engine.jiraUrls)
        val start = entry("flight_demo::flight::engine::Engine::start")
        assertEquals("Method", start.elementType)
        assertEquals("flight_demo::flight::engine::Engine", start.parentClassName)
        assertEquals(RequirementsCoverageCalculator.CoverageLevel.NONE, start.coverage)
        assertEquals(1, RequirementsScanner.calculateClassCoverage(scan).getValue(start.parentClassName!!).totalMethods)

        assertTrue("flight_demo::platform [cfg(unix)]" in byName)
        assertTrue("flight_demo::platform [cfg(windows)]" in byName)
        assertFalse(scan.any { it.elementName.startsWith("private_helper") })
        assertFalse(scan.any { it.elementName == "LIMIT" })
        assertFalse(scan.any { it.elementName.startsWith("integration_helper") })

        val complete = scan(
            RequirementsScanner.ScanConfig(includePrivateMethods = true, includeTestClasses = true, includeFields = true)
        ).map { it.fullyQualifiedName }
        assertTrue("flight_demo::private_helper" in complete, complete.toString())
        assertTrue("flight_demo::LIMIT" in complete, complete.toString())
        assertTrue("flight_demo::tests::integration::integration_helper" in complete, complete.toString())
    }

    @Test
    fun `navigation pointer tracks the full item range`() {
        val altitude = scan(RequirementsScanner.ScanConfig()).let { entries ->
            entries.singleOrNull { it.fullyQualifiedName == "flight_demo::calculate_altitude" }
                ?: error("Scanner entries: ${entries.map { it.fullyQualifiedName }}")
        }
        val text = ReadAction.compute<String, RuntimeException> {
            val range = requireNotNull(RequirementsScanner.liveNavigationRange(altitude))
            range.substring(altitude.elementPointer.containingFile!!.text)
        }

        assertTrue(text.startsWith("#[requirements(value"), text)
        assertTrue(text.endsWith("pub fn calculate_altitude() -> f64 { 0.0 }"), text)
        assertTrue(altitude.virtualFile!!.path.endsWith("src/lib.rs"))
    }

    @Test
    fun `navigation uses the suffixed identity of duplicate cfg items`() {
        val file = fixture.tempDirFixture.findOrCreateDir("src").findChild("lib.rs")
        ReadAction.run<RuntimeException> {
            val items = RustTraceFiles.analysis(requireNotNull(fixture.psiManager.findFile(requireNotNull(file))))
                .items.filter { it.name == "platform" }
            val identities = items.mapNotNull {
                RustRequirementsScanner.scannedIdentity(
                    fixture.project,
                    requireNotNull(file),
                    it,
                    RequirementsScanner.ScanConfig()
                )
            }

            assertEquals(
                listOf(
                    "flight_demo::platform [cfg(unix)]",
                    "flight_demo::platform [cfg(windows)]"
                ),
                identities
            )
        }
    }

    @Test
    fun `qualified names stay stable when private scope changes`() {
        val publicOnly = scan(RequirementsScanner.ScanConfig())
            .single { it.requirementIds == listOf("QVLX-SRS-VISIBILITY") }
        val withPrivate = scan(RequirementsScanner.ScanConfig(includePrivateMethods = true))
            .single { it.startOffset == publicOnly.startOffset && it.virtualFile == publicOnly.virtualFile }

        assertEquals(
            """flight_demo::shared_visibility [cfg(target_os = "linux")]""",
            publicOnly.fullyQualifiedName
        )
        assertEquals(publicOnly.fullyQualifiedName, withPrivate.fullyQualifiedName)
        assertEquals(
            setOf(
                """flight_demo::shared_visibility [cfg(target_os = "linux")]""",
                """flight_demo::shared_visibility [cfg(target_os = "windows")]"""
            ),
            scan(RequirementsScanner.ScanConfig(includePrivateMethods = true))
                .filter { it.elementName == "shared_visibility()" }
                .mapTo(mutableSetOf()) { it.fullyQualifiedName }
        )
    }

    @Test
    fun `inspection reports marker syntax and evidence policy problems`() {
        RequirementsComplianceSettings.getInstance(fixture.project).update(
            "DO178C",
            customLabels = "",
            jiraBaseUrl = "",
            requireClassification = false,
            requireExternalLink = true,
            requireDescription = true
        )
        val file = fixture.addFileToProject(
            "src/checks.rs",
            """
            #[requirements(value = "QVLX-SRS-003", classification = "ZZ", jiraUrls = "x")]
            pub fn check() {}

            #[requirements("QVLX-SRS-004")]
            mod misplaced {}
            """.trimIndent()
        )

        val messages = ReadAction.compute<List<String>, RuntimeException> {
            RustRequirementsMarkerInspection()
                .checkFile(file, InspectionManager.getInstance(fixture.project), false)
                .map(ProblemDescriptor::getDescriptionTemplate)
        }

        assertTrue(messages.any { it.contains("use 'jira_urls'") }, messages.toString())
        assertTrue(messages.any { it.startsWith("Classification 'ZZ' is not defined") }, messages.toString())
        assertTrue(messages.any { it.contains("valid external requirement link is required") }, messages.toString())
        assertTrue(messages.any { it.contains("implementation rationale is required") }, messages.toString())
        assertTrue(messages.any { it.startsWith("Modules are not traced") }, messages.toString())
    }

    @Test
    fun `inspection quick fixes edit the marker in place`() {
        RequirementsComplianceSettings.getInstance(fixture.project).update(
            "DO178C",
            customLabels = "",
            jiraBaseUrl = "",
            requireClassification = true,
            requireExternalLink = false,
            requireDescription = true
        )
        val file = fixture.addFileToProject(
            "src/fixes.rs",
            """
            pub fn untouched() {}

            /// @requirements(
            ///     "QVLX-SRS-003",
            /// )
            pub fn check() {}
            """.trimIndent()
        )
        val descriptors = ReadAction.compute<List<ProblemDescriptor>, RuntimeException> {
            RustRequirementsMarkerInspection()
                .checkFile(file, InspectionManager.getInstance(fixture.project), true)
                .toList()
        }
        val fixes = descriptors.flatMap { descriptor ->
            descriptor.fixes.orEmpty().filterIsInstance<LocalQuickFix>().map { descriptor to it }
        }
        assertEquals(
            listOf("Add software level 'A'", "Add implementation rationale placeholder"),
            fixes.map { it.second.name }
        )

        fixes.forEach { (descriptor, fix) ->
            WriteCommandAction.runWriteCommandAction(fixture.project) {
                fix.applyFix(fixture.project, descriptor)
            }
        }

        assertEquals(
            """
            pub fn untouched() {}

            /// @requirements(
            ///     "QVLX-SRS-003",
            ///     classification = "A",
            ///     description = "${RequirementsAnnotationQuickFixLogic.RATIONALE_PLACEHOLDER}",
            /// )
            pub fn check() {}
            """.trimIndent(),
            ReadAction.compute<String, RuntimeException> { file.text }
        )
    }

    private fun scan(config: RequirementsScanner.ScanConfig): List<RequirementsScanner.CodeElementInfo> =
        ReadAction.compute<List<RequirementsScanner.CodeElementInfo>, RuntimeException> {
            RustRequirementsScanner().scan(fixture.project, config)
        }
}
