package local.aiusermanager.core.update;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SemanticVersionTest {
    @Test void comparesNumericSegmentsAndOptionalVPrefix() {
        assertTrue(SemanticVersion.parse("v1.0.10").compareTo(SemanticVersion.parse("1.0.9")) > 0);
        assertEquals(0, SemanticVersion.parse("v1.0.0").compareTo(SemanticVersion.parse("1.0.0")));
        assertTrue(SemanticVersion.parse("1.0.0").compareTo(SemanticVersion.parse("1.0.0-rc.1")) > 0);
        assertTrue(SemanticVersion.parse("1.0.0-rc.2").compareTo(SemanticVersion.parse("1.0.0-rc.10")) < 0);
        assertTrue(SemanticVersion.parse("1.1.0").compareTo(SemanticVersion.parse("1.0.5")) > 0);
    }

    @Test void rejectsMalformedVersions() {
        assertThrows(IllegalArgumentException.class, () -> SemanticVersion.parse("1.0"));
        assertThrows(IllegalArgumentException.class, () -> SemanticVersion.parse("1.0.0-01"));
    }
}
