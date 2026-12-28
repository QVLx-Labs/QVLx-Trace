package com.qvlx.requirements

import com.qvlx.requirements.RustTraceParser.ItemKind
import com.qvlx.requirements.RustTraceParser.MarkerSyntax
import java.nio.file.Path
import kotlin.io.path.readText
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RustTraceParserTest {

    @Test
    fun `attribute marker extracts every key and spans the whole item`() {
        val source = """
            use qvlx_trace::requirements;

            #[requirements(
                value = ["QVLX-SRS-004", "QVLX-SRS-005"],
                jira_urls = ["https://qvlx.atlassian.net/browse/KAN-7", r"https://qvlx.atlassian.net/browse/KAN-11"],
                description = "Validates \"redundant\" sensors",
                classification = "A",
            )]
            pub fn validate_sensor_data(readings: &[f64]) -> bool {
                readings.iter().all(|r| r.is_finite())
            }
        """.trimIndent()

        val item = RustTraceParser.parse(source).items.single()
        val marker = requireNotNull(item.marker)

        assertEquals(ItemKind.FUNCTION, item.kind)
        assertEquals("validate_sensor_data", item.name)
        assertTrue(item.isPublic)
        assertEquals(MarkerSyntax.ATTRIBUTE, marker.syntax)
        assertEquals(listOf("QVLX-SRS-004", "QVLX-SRS-005"), marker.requirementIds)
        assertEquals(
            listOf("https://qvlx.atlassian.net/browse/KAN-7", "https://qvlx.atlassian.net/browse/KAN-11"),
            marker.jiraUrls
        )
        assertEquals("Validates \"redundant\" sensors", marker.description)
        assertEquals("A", marker.classification)
        assertTrue(marker.problems.isEmpty(), marker.problems.toString())
        assertEquals(source.indexOf("#[requirements"), item.startOffset)
        assertEquals(source.length, item.endOffset)
        assertEquals("validate_sensor_data", source.substring(item.nameOffset, item.nameEndOffset))
    }

    @Test
    fun `positional IDs and the crate-qualified attribute path are recognized`() {
        val item = RustTraceParser.parse(
            """#[qvlx_trace::requirements("QVLX-SRS-001", "KAN-9", classification = "B")] fn helper() {}"""
        ).items.single()

        assertFalse(item.isPublic)
        assertEquals(listOf("QVLX-SRS-001", "KAN-9"), item.marker?.requirementIds)
        assertEquals("B", item.marker?.classification)
    }

    @Test
    fun `doc comment markers span lines in line and block comments`() {
        val source = """
            /// Calculates altitude.
            ///
            /// @requirements(
            ///     value = "QVLX-SRS-001",
            ///     jira_urls = "https://qvlx.atlassian.net/browse/KAN-9",
            ///     description = "Uses the barometric formula",
            /// )
            pub fn calculate_altitude() -> f64 { 0.0 }

            /**
             * Block form.
             * @requirements("QVLX-SRS-002", classification = "B")
             */
            pub const MAX_ALTITUDE_M: f64 = 15_240.0;

            /// Mentions @requirements in prose without opening a marker.
            pub fn prose() {}
        """.trimIndent()

        val result = RustTraceParser.parse(source)
        val altitude = result.items.single { it.name == "calculate_altitude" }
        val constant = result.items.single { it.name == "MAX_ALTITUDE_M" }
        val altitudeMarker = requireNotNull(altitude.marker)

        assertEquals(MarkerSyntax.DOC_COMMENT, altitudeMarker.syntax)
        assertEquals(listOf("QVLX-SRS-001"), altitudeMarker.requirementIds)
        assertEquals(listOf("https://qvlx.atlassian.net/browse/KAN-9"), altitudeMarker.jiraUrls)
        assertEquals("Uses the barometric formula", altitudeMarker.description)
        assertTrue(altitudeMarker.problems.isEmpty(), altitudeMarker.problems.toString())
        val markerText = source.substring(altitudeMarker.startOffset, altitudeMarker.endOffset)
        assertTrue(markerText.startsWith("@requirements(") && markerText.endsWith(")"), markerText)
        assertEquals(source.indexOf("/// Calculates"), altitude.startOffset)

        assertEquals(ItemKind.CONSTANT, constant.kind)
        assertEquals(listOf("QVLX-SRS-002"), constant.marker?.requirementIds)
        assertEquals("B", constant.marker?.classification)
        assertTrue(constant.marker?.problems.orEmpty().isEmpty())

        assertNull(result.items.single { it.name == "prose" }.marker)
    }

    @Test
    fun `impl and trait owners determine kind, visibility, and qualified names`() {
        val source = """
            pub struct Engine<T> { thrust: T }

            impl<T: Copy> Engine<T> {
                pub fn start(&self) {}
                fn stop(&self) {}
                pub(crate) fn idle(&self) {}
                pub(self) fn hidden(&self) {}
                pub const MAX: u8 = 3;
            }

            impl<T> core::fmt::Display for Engine<T> where T: Copy {
                fn fmt(&self, f: &mut core::fmt::Formatter<'_>) -> core::fmt::Result { Ok(()) }
            }

            trait Control { fn arm(&self); }

            pub trait Telemetry { fn report(&self) -> u8 { 0 } }
        """.trimIndent()

        val items = RustTraceParser.parse(source).items.associateBy { it.name }
        val module = listOf("demo", "flight")

        assertEquals(ItemKind.STRUCT, items.getValue("Engine").kind)
        assertEquals(ItemKind.METHOD, items.getValue("start").kind)
        assertTrue(items.getValue("start").isPublic)
        assertFalse(items.getValue("stop").isPublic)
        assertTrue(items.getValue("idle").isPublic)
        assertFalse(items.getValue("hidden").isPublic)
        assertEquals(ItemKind.CONSTANT, items.getValue("MAX").kind)
        assertTrue(items.getValue("fmt").isPublic)
        assertFalse(items.getValue("arm").isPublic)
        assertTrue(items.getValue("report").isPublic)
        assertEquals(ItemKind.TRAIT, items.getValue("Telemetry").kind)

        assertEquals("demo::flight::Engine::start", RustTraceNaming.qualifiedName(module, items.getValue("start")))
        assertEquals(
            "<demo::flight::Engine as core::fmt::Display>::fmt",
            RustTraceNaming.qualifiedName(module, items.getValue("fmt"))
        )
        assertEquals("demo::flight::Telemetry::report", RustTraceNaming.qualifiedName(module, items.getValue("report")))
        assertEquals("demo::flight::Engine", RustTraceNaming.parentName(module, items.getValue("fmt")))
        assertNull(RustTraceNaming.parentName(module, items.getValue("Engine")))
        assertEquals("Engine::start()", RustTraceNaming.displayName(items.getValue("start")))
        assertEquals("<Engine as core::fmt::Display>::fmt()", RustTraceNaming.displayName(items.getValue("fmt")))
        assertEquals("Engine::MAX", RustTraceNaming.displayName(items.getValue("MAX")))
    }

    @Test
    fun `test context comes from test attributes and cfg test modules`() {
        val items = RustTraceParser.parse(
            """
            #[cfg(test)]
            mod tests {
                #[test]
                fn checks() {}
                pub fn helper() {}
            }

            #[tokio::test]
            async fn async_check() {}

            #[cfg(not(test))]
            pub fn production() {}

            #[cfg(all(test, feature = "sim"))]
            pub fn sim_only() {}
            """.trimIndent()
        ).items.associateBy { it.name }

        assertTrue(items.getValue("checks").isTest)
        assertTrue(items.getValue("helper").isTest)
        assertEquals(listOf("tests"), items.getValue("helper").modulePath)
        assertTrue(items.getValue("async_check").isTest)
        assertFalse(items.getValue("production").isTest)
        assertEquals(listOf("not(test)"), items.getValue("production").cfg)
        assertTrue(items.getValue("sim_only").isTest)

        assertTrue(RustTraceParser.parse("#![cfg(test)]\npub fn only_in_tests() {}").items.single().isTest)
    }

    @Test
    fun `strings, comments, char literals, and raw identifiers do not create items`() {
        val source = """
            const FAKE: &str = "fn not_an_item() {} #[requirements(\"X\")]";
            const RAW: &str = r#"pub fn also_not() { "#;
            // fn commented_out() {}
            /* outer /* nested fn nested_comment() {} */ still comment */
            pub fn r#type<'a>(x: &'a str) -> char { let c = '{'; let q = '\''; let _ = b'}'; c }
            pub fn after() {}
        """.trimIndent()

        val result = RustTraceParser.parse(source)

        assertEquals(listOf("FAKE", "RAW", "type", "after"), result.items.map { it.name })
        val rawIdentifier = result.items.single { it.name == "type" }
        assertEquals("r#type", source.substring(rawIdentifier.nameOffset, rawIdentifier.nameEndOffset))
        assertTrue(result.strayMarkers.isEmpty())
    }

    @Test
    fun `argument errors and misplaced markers are reported`() {
        val source = """
            #[requirements(value = "A", value = "B", jiraUrls = "x", level = "A", classification = 3, description = ["a"])]
            pub fn bad() {}

            #[requirements("A")]
            mod not_traced {}

            #[requirements("B")]
            impl Foo {}

            /// @requirements("C")
            #[requirements("D")]
            pub fn twice() {}

            #[requirements = "E"]
            pub fn key_value() {}

            #[requirements("F")]
        """.trimIndent()

        val result = RustTraceParser.parse(source)
        val problems = result.items.single { it.name == "bad" }.marker!!.problems.map { it.message }

        assertTrue(problems.any { it == "Duplicate requirements key 'value'" }, problems.toString())
        assertTrue(problems.any { it.contains("use 'jira_urls'") }, problems.toString())
        assertTrue(problems.any { it.contains("'level' is not supported") }, problems.toString())
        assertTrue(problems.any { it == "'classification' must be a string literal" }, problems.toString())
        assertTrue(problems.any { it == "'description' takes a single string literal" }, problems.toString())
        assertEquals(listOf("A"), result.items.single { it.name == "bad" }.marker!!.requirementIds)

        assertEquals(listOf("C"), result.items.single { it.name == "twice" }.marker?.requirementIds)
        assertTrue(result.items.single { it.name == "key_value" }.marker!!.problems.isNotEmpty())
        val reasons = result.strayMarkers.map { it.reason }
        assertEquals(4, reasons.size, reasons.toString())
        assertTrue(reasons.any { it.startsWith("Modules are not traced") })
        assertTrue(reasons.any { it.startsWith("impl blocks are not traced") })
        assertTrue(reasons.any { it.startsWith("Only one requirements marker") })
        assertTrue(reasons.any { it.startsWith("Requirements marker is not attached") })
    }

    @Test
    fun `item forms are recognized and foreign or macro items are skipped`() {
        val result = RustTraceParser.parse(
            """
            extern "C" { fn c_abs(x: i32) -> i32; }
            macro_rules! square { (${'$'}x:expr) => { ${'$'}x * ${'$'}x }; }
            use std::fmt;
            type Meters = f64;
            pub struct Pair(pub u8, Vec<u8>);
            pub struct Matrix<const N: usize> where [u8; N]: Sized { cells: [[u8; N]; N] }
            pub struct Unit;
            pub enum Mode { Idle, Armed { level: u8 } }
            pub union Bits { word: u32, bytes: [u8; 4] }
            pub static mut COUNTER: u32 = 0;
            pub unsafe extern "C" fn exported() {}
            pub const fn compute() -> u8 { 1 }
            pub async unsafe fn later() {}
            square!(3);
            pub fn last() -> Vec<Vec<u8>> { vec![] }
            """.trimIndent()
        )

        assertEquals(
            listOf(
                "Pair" to ItemKind.STRUCT,
                "Matrix" to ItemKind.STRUCT,
                "Unit" to ItemKind.STRUCT,
                "Mode" to ItemKind.ENUM,
                "Bits" to ItemKind.UNION,
                "COUNTER" to ItemKind.STATIC,
                "exported" to ItemKind.FUNCTION,
                "compute" to ItemKind.FUNCTION,
                "later" to ItemKind.FUNCTION,
                "last" to ItemKind.FUNCTION
            ),
            result.items.map { it.name to it.kind }
        )
    }

    @Test
    fun `items declared in function bodies are traced below the function path`() {
        val source = """
            #[test]
            fn outer_test() {
                #[requirements("L-1")]
                fn local() -> u8 { 5 }

                let value = {
                    /// @requirements("L-2")
                    pub struct Probe;
                    Probe
                };
                std::thread::spawn(move || {
                    #[requirements("L-3")]
                    fn in_closure() {}
                });
                let pointer: *const u8 = core::ptr::null();
                let fn_pointer: fn() -> u8 = local;
                let inline = const { 1 + 1 };
                unsafe { let _ = *pointer; }
                async move {};
                #[requirements("STATEMENT")]
                let ignored = 1;
            }

            pub struct Engine;
            impl Engine {
                pub fn start(&self) {
                    #[requirements("L-4")]
                    fn check() {}
                }
            }
            impl Drive for Engine {
                fn go(&self) {
                    const LIMIT: u8 = 3;
                    struct Local;
                    impl Local { pub fn run(&self) {} }
                }
            }
        """.trimIndent()

        val result = RustTraceParser.parse(source)
        val byName = result.items.associateBy { RustTraceNaming.qualifiedName(listOf("app"), it) }

        assertEquals(
            listOf(
                "app::outer_test", "app::outer_test::local", "app::outer_test::Probe", "app::outer_test::in_closure",
                "app::Engine", "app::Engine::start", "app::Engine::start::check", "<app::Engine as Drive>::go",
                "app::<Engine as Drive>::go::LIMIT", "app::<Engine as Drive>::go::Local",
                "app::<Engine as Drive>::go::Local::run"
            ),
            byName.keys.toList()
        )
        assertEquals(listOf("L-1"), byName.getValue("app::outer_test::local").marker!!.requirementIds)
        assertEquals(MarkerSyntax.DOC_COMMENT, byName.getValue("app::outer_test::Probe").marker!!.syntax)
        assertEquals(listOf("L-3"), byName.getValue("app::outer_test::in_closure").marker!!.requirementIds)
        assertEquals(listOf("L-4"), byName.getValue("app::Engine::start::check").marker!!.requirementIds)
        assertTrue(byName.getValue("app::outer_test::local").isTest)
        assertFalse(byName.getValue("app::Engine::start::check").isTest)
        assertFalse(byName.getValue("app::outer_test::Probe").isPublic)
        assertFalse(byName.getValue("app::<Engine as Drive>::go::Local::run").isPublic)
        assertEquals(
            listOf("Requirements marker is not attached to a traced Rust item (fn, struct, enum, union, trait, const, or static)"),
            result.strayMarkers.map { it.reason }
        )
    }

    @Test
    fun `every marker is either traced or reported`() {
        val source = """
            macro_rules! traced {
                (${'$'}id:literal) => {
                    #[requirements(${'$'}id)]
                    pub fn generated() {}
                };
            }

            pub struct Telemetry {
                #[requirements("FIELD")]
                pub altitude: u32,
            }

            pub enum Mode {
                /// @requirements("VARIANT")
                Idle,
            }

            #[cfg_attr(feature = "trace", requirements("COND"))]
            pub fn conditional() {}

            pub const TABLE: u8 = {
                #[requirements("INIT")]
                fn helper() -> u8 { 1 }
                helper()
            };

            pub fn body() {
                my_macro! {
                    #[requirements("ARG")]
                    fn inside() {}
                }
                match 1 {
                    #[requirements("ARM")]
                    _ => {}
                }
            }
        """.trimIndent()

        val result = RustTraceParser.parse(source)
        fun kind(reason: String) = when {
            reason.startsWith("Requirements markers inside macros") -> "macro"
            reason.startsWith("Requirements markers inside cfg_attr") -> "cfg_attr"
            reason.startsWith("Requirements marker is not on a traced Rust item") -> "position"
            reason.startsWith("Requirements marker is not attached") -> "not attached"
            else -> reason
        }

        assertEquals(listOf("Telemetry", "Mode", "conditional", "TABLE", "body"), result.items.map { it.name })
        assertTrue(result.items.none { it.marker != null })
        assertEquals(
            listOf(
                3 to "macro", 9 to "position", 14 to "position", 18 to "cfg_attr",
                22 to "position", 29 to "macro", 33 to "not attached"
            ),
            result.strayMarkers.map { stray ->
                source.substring(0, stray.marker.startOffset).count { it == '\n' } + 1 to kind(stray.reason)
            }
        )

        val markersRs = RustTraceParser.parse(Path.of("rust", "qvlx-trace", "tests", "markers.rs").readText())
        assertEquals(13, markersRs.items.count { it.marker != null })
        assertEquals(listOf("QVLX-SRS-040"), markersRs.items.single { it.name == "local" }.marker!!.requirementIds)
        assertEquals(listOf("macro"), markersRs.strayMarkers.map { kind(it.reason) })
    }

    @Test
    fun `impl self types are simplified for naming`() {
        assertEquals("Engine", RustTraceParser.simplifyTypeName("&'a mut Engine<T>"))
        assertEquals("crate::flight::Engine", RustTraceParser.simplifyTypeName("crate :: flight :: Engine<T, U>"))
        assertEquals("Telemetry", RustTraceParser.simplifyTypeName("dyn Telemetry"))
        assertEquals("[u8; 4]", RustTraceParser.simplifyTypeName("[u8; 4]"))
    }

    @Test
    fun `shipped Rust example parses cleanly and mirrors the Java example traces`() {
        val source = Path.of("rust", "qvlx-trace-example", "src", "lib.rs").readText()
        val result = RustTraceParser.parse(source)
        val marked = result.items.filter { it.marker != null }.associateBy { it.name }

        assertEquals(emptyList<RustTraceParser.StrayMarker>(), result.strayMarkers)
        assertEquals(emptyList<RustTraceParser.Problem>(), marked.values.flatMap { it.marker!!.problems })
        assertEquals(
            setOf(
                "calculate_altitude", "validate_sensor_data", "MAX_ALTITUDE", "FlightController",
                "initiate_emergency_landing", "helper_calculation", "utility_function", "minor_safety_check",
                "read_sensor"
            ),
            marked.keys
        )
        val controller = marked.getValue("FlightController").marker!!
        assertEquals(MarkerSyntax.DOC_COMMENT, controller.syntax)
        assertEquals(listOf("QVLX-SRS-012", "QVLX-SRS-014"), controller.requirementIds)
        assertEquals(2, controller.jiraUrls.size)
        assertEquals(emptyList<String>(), marked.getValue("helper_calculation").marker!!.jiraUrls)
    }

    @Test
    fun `naming follows the Cargo layout`() {
        assertEquals(
            "flight_controller",
            RustTraceNaming.packageName(
                """
                [workspace]
                members = ["x"]
                name = "not-the-package"

                [package] # comment
                version = "0.1.0"
                name = "flight_controller"

                [dependencies]
                name = "other"
                """.trimIndent()
            )
        )
        assertNull(RustTraceNaming.packageName("[workspace]\nmembers = []"))
        assertEquals("flight_sim", RustTraceNaming.crateIdentifier("flight-sim"))
        assertEquals(emptyList<String>(), RustTraceNaming.modulePath("src/lib.rs"))
        assertEquals(emptyList<String>(), RustTraceNaming.modulePath("src/main.rs"))
        assertEquals(listOf("flight", "engine"), RustTraceNaming.modulePath("src/flight/engine.rs"))
        assertEquals(listOf("flight"), RustTraceNaming.modulePath("src/flight/mod.rs"))
        assertEquals(listOf("bin", "ground_station"), RustTraceNaming.modulePath("src/bin/ground-station.rs"))
        assertEquals(listOf("bin", "tool"), RustTraceNaming.modulePath("src/bin/tool/main.rs"))
        assertEquals(listOf("examples", "flight_controller"), RustTraceNaming.modulePath("examples/flight_controller.rs"))
        assertTrue(RustTraceNaming.isTestPath("tests/integration.rs"))
        assertTrue(RustTraceNaming.isTestPath("benches/throughput.rs"))
        assertFalse(RustTraceNaming.isTestPath("src/tests.rs"))
    }

    @Test
    fun `scan scope maps Rust visibility, tests, and const items`() {
        val items = RustTraceParser.parse(
            """
            pub fn public_fn() {}
            fn private_fn() {}
            struct PrivateType;
            pub const LIMIT: u8 = 1;
            #[test] fn unit_test() {}
            """.trimIndent()
        ).items.associateBy { it.name }
        val defaults = RequirementsScanner.ScanConfig()
        val everything = RequirementsScanner.ScanConfig(
            includePrivateMethods = true,
            includeTestClasses = true,
            includeFields = true
        )

        assertTrue(RustRequirementsScanner.includes(items.getValue("public_fn"), false, defaults))
        assertFalse(RustRequirementsScanner.includes(items.getValue("private_fn"), false, defaults))
        assertTrue(RustRequirementsScanner.includes(items.getValue("PrivateType"), false, defaults))
        assertFalse(RustRequirementsScanner.includes(items.getValue("LIMIT"), false, defaults))
        assertFalse(RustRequirementsScanner.includes(items.getValue("unit_test"), false, defaults))
        assertFalse(RustRequirementsScanner.includes(items.getValue("public_fn"), true, defaults))
        assertTrue(items.values.all { RustRequirementsScanner.includes(it, true, everything) })
    }
}
