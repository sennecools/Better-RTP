package com.betterrtp.ui;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PagesTest {
    @Test
    void emptyListHasOneEmptyPage() {
        assertEquals(new Pages(0, 1, 0, 0), Pages.of(0, 45, 3));
    }

    @Test
    void fullPageDoesNotSpillOver() {
        assertEquals(new Pages(0, 1, 0, 45), Pages.of(45, 45, 0));
    }

    @Test
    void lastPageHoldsTheRemainder() {
        assertEquals(new Pages(2, 3, 90, 91), Pages.of(91, 45, 2));
    }

    @Test
    void requestedPageIsClamped() {
        assertEquals(1, Pages.of(46, 45, 9).page());
        assertEquals(0, Pages.of(46, 45, -1).page());
    }

    @Test
    void filterCyclesThroughAllInBothDirections() {
        List<String> mods = List.of("minecraft", "terralith");
        assertEquals("minecraft", Pages.cycle(mods, null, 1));
        assertEquals("terralith", Pages.cycle(mods, "minecraft", 1));
        assertNull(Pages.cycle(mods, "terralith", 1));
        assertEquals("terralith", Pages.cycle(mods, null, -1));
        assertNull(Pages.cycle(mods, "minecraft", -1));
    }
}
