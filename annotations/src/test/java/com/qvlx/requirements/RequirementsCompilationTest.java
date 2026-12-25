package com.qvlx.requirements;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RequirementsCompilationTest {
    @Requirements(
        value = "REQ-001",
        jiraUrls = "https://example.test/REQ-001",
        description = "Verifies a source-level trace",
        classification = "A"
    )
    static class Fixture {
    }

    @io.github.stashakkori.requirements.Requirements(level = "A")
    static class PreviousFixture {
    }

    @org.example.requirements.Requirements(level = "B")
    static class LegacyFixture {
    }

    @Test
    void annotationCanBeConsumedWithoutTheIntellijRuntime() {
        Requirements annotation = Fixture.class.getAnnotation(Requirements.class);

        assertEquals("REQ-001", annotation.value()[0]);
        assertEquals("A", annotation.classification());
    }

    @Test
    void compatibilityAnnotationsRemainConsumable() {
        assertEquals(
            "A",
            PreviousFixture.class
                .getAnnotation(io.github.stashakkori.requirements.Requirements.class)
                .level()
        );
        assertEquals(
            "B",
            LegacyFixture.class
                .getAnnotation(org.example.requirements.Requirements.class)
                .level()
        );
    }
}
