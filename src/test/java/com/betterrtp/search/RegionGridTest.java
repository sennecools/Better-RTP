package com.betterrtp.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.List;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

class RegionGridTest {
    private static final Bounds WORLD = new Bounds(-29_999_000, -29_999_000, 29_999_000, 29_999_000);

    @Test
    void enumeratesEveryOverlappingCell() {
        Annulus annulus = new Annulus(0, 0, 1500, 2000, WORLD);
        int cell = 32 * 16;
        List<RegionGrid.Cell> cells = RegionGrid.cells(annulus, cell, 1000, new SplittableRandom(1));
        int expected = 0;
        for (int x = -4; x <= 3; x++) {
            for (int z = -4; z <= 3; z++) {
                if (RegionGrid.overlaps(annulus, cell, new RegionGrid.Cell(x, z))) expected++;
            }
        }
        assertEquals(expected, cells.size());
        assertEquals(cells.size(), new HashSet<>(cells).size());
        assertFalse(cells.contains(new RegionGrid.Cell(0, 0)));
        assertTrue(cells.stream().allMatch(c -> RegionGrid.overlaps(annulus, cell, c)));
    }

    @Test
    void excludesCellsInsideHoleAndBeyondBorder() {
        Annulus annulus = new Annulus(0, 0, 3000, 4000, new Bounds(-5000, -5000, 5000, 0));
        assertFalse(RegionGrid.overlaps(annulus, 512, new RegionGrid.Cell(0, -1)));
        assertFalse(RegionGrid.overlaps(annulus, 512, new RegionGrid.Cell(0, 6)));
        assertTrue(RegionGrid.overlaps(annulus, 512, new RegionGrid.Cell(0, -7)));
    }

    @Test
    void limitIsHonoured() {
        Annulus annulus = new Annulus(0, 0, 0, 100_000, WORLD);
        List<RegionGrid.Cell> cells = RegionGrid.cells(annulus, 16, 50, new SplittableRandom(2));
        assertEquals(50, cells.size());
        assertTrue(cells.stream().allMatch(c -> RegionGrid.overlaps(annulus, 16, c)));
    }

    @Test
    void deterministicForSeed() {
        Annulus annulus = new Annulus(10, 10, 100, 3000, WORLD);
        assertEquals(RegionGrid.cells(annulus, 256, 20, new SplittableRandom(9)),
                RegionGrid.cells(annulus, 256, 20, new SplittableRandom(9)));
    }

    @Test
    void emptyWhenUnreachable() {
        Annulus annulus = new Annulus(0, 0, 1000, 2000, new Bounds(-10, -10, 10, 10));
        assertTrue(RegionGrid.cells(annulus, 512, 10, new SplittableRandom(1)).isEmpty());
    }
}
