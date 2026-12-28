//! Live examples demonstrating QVLx Trace requirements markers in Rust.
//!
//! This crate mirrors the Java example in
//! `examples/src/main/java/com/qvlx/requirements/Example.java`. It links items to
//! the development requirements in `qvlx.atlassian.net` and intentionally mixes
//! fully traced, partially traced, and uncovered items so the gutter icons,
//! matrix, review queue, filters, and navigation can all be exercised in
//! RustRover. Both marker forms are shown: the compile-time-checked
//! `#[requirements(...)]` attribute and the dependency-free doc-comment form.

use qvlx_trace::requirements;

/// Example function with a single requirement and Jira link.
#[requirements(
    value = "QVLX-SRS-001",
    jira_urls = "https://qvlx.atlassian.net/browse/KAN-9",
    description = "Demonstrates a single requirement linked to the live QVLx Trace Jira baseline",
    classification = "A"
)]
pub fn calculate_altitude(pressure: f64, temperature: f64) -> f64 {
    let _ = (pressure, temperature);
    0.0
}

/// Example function with multiple requirements and Jira links.
#[requirements(
    value = ["QVLX-SRS-004", "QVLX-SRS-005"],
    jira_urls = [
        "https://qvlx.atlassian.net/browse/KAN-7",
        "https://qvlx.atlassian.net/browse/KAN-11",
    ],
    description = "Demonstrates multiple requirements with live Jira links",
    classification = "A"
)]
pub fn validate_sensor_data(sensor_readings: &[f64]) -> bool {
    let _ = sensor_readings;
    true
}

/// Example constant with requirement tracking, scanned when fields are included.
#[requirements(
    value = "QVLX-SRS-002",
    jira_urls = "https://qvlx.atlassian.net/browse/KAN-8",
    description = "Demonstrates requirement tracing on an optionally scanned constant",
    classification = "B"
)]
pub const MAX_ALTITUDE: f64 = 50_000.0;

/// Example type-level requirement written in the doc-comment form.
///
/// @requirements(
///     value = ["QVLX-SRS-012", "QVLX-SRS-014"],
///     jira_urls = [
///         "https://qvlx.atlassian.net/browse/KAN-19",
///         "https://qvlx.atlassian.net/browse/KAN-24",
///     ],
///     description = "Demonstrates type-level trace aggregation against live requirements",
///     classification = "A"
/// )
pub struct FlightController;

impl FlightController {
    #[qvlx_trace::requirements(
        value = "QVLX-SRS-020",
        jira_urls = "https://qvlx.atlassian.net/browse/KAN-23",
        description = "Demonstrates a critical trace that opens in the QVLx Trace UI",
        classification = "A"
    )]
    pub fn initiate_emergency_landing(&self) {
        // Critical safety implementation
    }
}

/// Uncovered function: no requirements marker (0% coverage).
pub fn do_nothing() {
    // This function has no requirements and should show as 0% coverage.
}

/// Function with a requirement but no Jira link (50% coverage).
#[requirements(
    value = "QVLX-SRS-006",
    description = "Intentionally demonstrates a partial trace with no external link",
    classification = "C"
)]
pub fn helper_calculation(input: f64) -> f64 {
    input * 2.0
}

/// Another uncovered function.
pub fn format_output(data: &str) -> String {
    format!("Output: {}", data)
}

/// Function with a low classification.
#[requirements(
    value = "QVLX-SRS-009",
    jira_urls = "https://qvlx.atlassian.net/browse/KAN-5",
    description = "Demonstrates an E-classification trace with a live Jira link",
    classification = "E"
)]
pub fn utility_function() {
    // Low criticality function
}

/// Function with classification D, written in the doc-comment form.
///
/// @requirements("QVLX-SRS-010", jira_urls = "https://qvlx.atlassian.net/browse/KAN-14", description = "Demonstrates a D-classification trace with a live Jira link", classification = "D")
pub fn minor_safety_check() {
    // Minor criticality
}

/// Uncovered critical function that should be flagged.
pub fn critical_uncovered_method() {
    // This is a problem: critical function with no requirements.
    println!("Critical operation");
}

/// Type for exercising type-level coverage from its methods.
pub struct SensorSystem;

impl SensorSystem {
    #[requirements(
        value = "QVLX-SRS-015",
        jira_urls = "https://qvlx.atlassian.net/browse/KAN-17",
        description = "Demonstrates a fully traced method on a partially traced type",
        classification = "B"
    )]
    pub fn read_sensor(&self) {
        // Covered method
    }

    pub fn process_sensor(&self) {
        // Uncovered method
    }

    pub fn calibrate_sensor(&self) {
        // Uncovered method
    }
}
