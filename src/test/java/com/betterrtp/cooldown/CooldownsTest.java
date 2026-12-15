package com.betterrtp.cooldown;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CooldownsTest {
    private static int reduced(int base, int level) {
        return Cooldowns.reduced(base, level, 0.005, 0.5);
    }

    @Test
    void levelReducesCooldown() {
        assertEquals(120, reduced(120, 0));
        assertEquals(90, reduced(120, 50));
        assertEquals(60, reduced(120, 100));
    }

    @Test
    void reductionIsCapped() {
        assertEquals(60, reduced(120, 1000));
        assertEquals(60, reduced(120, Integer.MAX_VALUE));
    }

    @Test
    void negativeLevelNeverLengthensCooldown() {
        assertEquals(120, reduced(120, -20));
    }

    @Test
    void partialSecondsRoundUp() {
        assertEquals(30, reduced(30, 1));
        assertEquals(29, reduced(30, 7));
    }

    @Test
    void floatingPointNoiseDoesNotAddASecond() {
        assertEquals(70, Cooldowns.reduced(100, 3, 0.1, 1.0));
        assertEquals(0, Cooldowns.reduced(100, 10, 0.1, 1.0));
    }
}
