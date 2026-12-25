package com.qvlx.requirements;

/**
 * Example class demonstrating the @Requirements annotation usage for DO-178 traceability
 */
public class Example {
    
    /**
     * Example method with single requirement and Jira link
     */
    @Requirements(
        value = "REQ-001",
        jiraUrls = "https://your-jira.atlassian.net/browse/PROJ-123",
        description = "Implements altitude calculation for flight control system",
        level = "A"
    )
    public double calculateAltitude(double pressure, double temperature) {
        // Implementation would go here
        return 0.0;
    }
    
    /**
     * Example method with multiple requirements and Jira links
     */
    @Requirements(
        value = {"REQ-002", "REQ-003", "REQ-004"},
        jiraUrls = {
            "https://your-jira.atlassian.net/browse/PROJ-124",
            "https://your-jira.atlassian.net/browse/PROJ-125"
        },
        description = "Validates sensor data for safety-critical operations",
        level = "A"
    )
    public boolean validateSensorData(double[] sensorReadings) {
        // Implementation would go here
        return true;
    }
    
    /**
     * Example field with requirement tracking
     */
    @Requirements(
        value = "REQ-005",
        jiraUrls = "https://your-jira.atlassian.net/browse/PROJ-126",
        description = "Maximum allowed altitude in feet",
        level = "B"
    )
    private static final double MAX_ALTITUDE = 50000.0;
    
    /**
     * Example class-level requirement
     */
    @Requirements(
        value = {"REQ-100", "REQ-101"},
        jiraUrls = "https://your-jira.atlassian.net/browse/PROJ-200",
        description = "Flight control system core functionality",
        level = "A"
    )
    public static class FlightController {
        
        @Requirements(
            value = "REQ-102",
            jiraUrls = "https://your-jira.atlassian.net/browse/PROJ-201",
            description = "Emergency landing procedure",
            level = "A"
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
        value = "REQ-006",
        description = "Helper method for calculations",
        level = "C"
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
        value = "REQ-007",
        jiraUrls = "https://your-jira.atlassian.net/browse/PROJ-130",
        description = "Low priority utility function",
        level = "E"
    )
    public void utilityFunction() {
        // Low criticality function
    }

    /**
     * Method with criticality D
     */
    @Requirements(
        value = "REQ-008",
        jiraUrls = "https://your-jira.atlassian.net/browse/PROJ-131",
        description = "Minor safety function",
        level = "D"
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
            value = "REQ-200",
            jiraUrls = "https://your-jira.atlassian.net/browse/PROJ-300",
            level = "B"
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
