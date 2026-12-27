package com.qvlx.requirements;

/**
 * Live examples demonstrating {@code @Requirements} annotations and navigation.
 */
public class Example {
    
    /**
     * Example method with single requirement and Jira link
     */
    @Requirements(
        value = "QVLX-SRS-001",
        jiraUrls = "https://qvlx.atlassian.net/browse/KAN-9",
        description = "Demonstrates a single requirement linked to the live QVLx Trace Jira baseline",
        classification = "A"
    )
    public double calculateAltitude(double pressure, double temperature) {
        // Implementation would go here
        return 0.0;
    }
    
    /**
     * Example method with multiple requirements and Jira links
     */
    @Requirements(
        value = {"QVLX-SRS-004", "QVLX-SRS-005"},
        jiraUrls = {
            "https://qvlx.atlassian.net/browse/KAN-7",
            "https://qvlx.atlassian.net/browse/KAN-11"
        },
        description = "Demonstrates multiple requirements with live Jira links",
        classification = "A"
    )
    public boolean validateSensorData(double[] sensorReadings) {
        // Implementation would go here
        return true;
    }
    
    /**
     * Example field with requirement tracking
     */
    @Requirements(
        value = "QVLX-SRS-002",
        jiraUrls = "https://qvlx.atlassian.net/browse/KAN-8",
        description = "Demonstrates requirement tracing on an optionally scanned field",
        classification = "B"
    )
    private static final double MAX_ALTITUDE = 50000.0;
    
    /**
     * Example class-level requirement
     */
    @Requirements(
        value = {"QVLX-SRS-012", "QVLX-SRS-014"},
        jiraUrls = {
            "https://qvlx.atlassian.net/browse/KAN-19",
            "https://qvlx.atlassian.net/browse/KAN-24"
        },
        description = "Demonstrates class-level trace aggregation against live requirements",
        classification = "A"
    )
    public static class FlightController {
        
        @Requirements(
            value = "QVLX-SRS-020",
            jiraUrls = "https://qvlx.atlassian.net/browse/KAN-23",
            description = "Demonstrates a critical trace that opens in the QVLx Trace UI",
            classification = "A"
        )
        public void initiateEmergencyLanding() {
            // Critical safety implementation
        }
    }

    /**
     * Uncovered method - no requirements annotation (0% coverage)
     */
    public void doNothing() {
        // This method has no requirements - should show as 0% coverage
    }

    /**
     * Method with requirements but no Jira link (50% coverage)
     */
    @Requirements(
        value = "QVLX-SRS-006",
        description = "Intentionally demonstrates a partial trace with no external link",
        classification = "C"
    )
    public double helperCalculation(double input) {
        return input * 2.0;
    }

    /**
     * Another uncovered method
     */
    public String formatOutput(String data) {
        return "Output: " + data;
    }

    /**
     * Method with different criticality levels for testing
     */
    @Requirements(
        value = "QVLX-SRS-009",
        jiraUrls = "https://qvlx.atlassian.net/browse/KAN-5",
        description = "Demonstrates an E-classification trace with a live Jira link",
        classification = "E"
    )
    public void utilityFunction() {
        // Low criticality function
    }

    /**
     * Method with criticality D
     */
    @Requirements(
        value = "QVLX-SRS-010",
        jiraUrls = "https://qvlx.atlassian.net/browse/KAN-14",
        description = "Demonstrates a D-classification trace with a live Jira link",
        classification = "D"
    )
    public void minorSafetyCheck() {
        // Minor criticality
    }

    /**
     * Uncovered critical method - should be flagged!
     */
    public void criticalUncoveredMethod() {
        // This is a problem - critical method with no requirements!
        System.out.println("Critical operation");
    }

    /**
     * Inner class for testing class-level coverage
     */
    public static class SensorSystem {

        @Requirements(
            value = "QVLX-SRS-015",
            jiraUrls = "https://qvlx.atlassian.net/browse/KAN-17",
            description = "Demonstrates a fully traced method in an inner class",
            classification = "B"
        )
        public void readSensor() {
            // Covered method
        }

        public void processSensor() {
            // Uncovered method
        }

        public void calibrateSensor() {
            // Uncovered method
        }
    }
}
