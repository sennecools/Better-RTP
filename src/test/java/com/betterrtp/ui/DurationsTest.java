package com.betterrtp.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DurationsTest {
    @Test
    void formatsOnlyTheUnitsThatAreSet() {
        assertEquals("0s", Durations.format(0));
        assertEquals("45s", Durations.format(45));
        assertEquals("1m 30s", Durations.format(90));
        assertEquals("1h", Durations.format(3600));
        assertEquals("1h 5s", Durations.format(3605));
    }
}
