package com.betterrtp.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import java.util.SplittableRandom;
import org.junit.jupiter.api.Test;

class AnnulusTest {
    private static final Bounds WORLD = new Bounds(-29_999_000, -29_999_000, 29_999_000, 29_999_000);

    @Test
    void samplesStayInsideRing() {
        Annulus annulus = new Annulus(100, -200, 500, 5000, WORLD);
        SplittableRandom random = new SplittableRandom(1);
        for (int i = 0; i < 5000; i++) {
            Candidate point = annulus.sample(random, 8).orElseThrow();
            long dx = point.x() - 100L;
            long dz = point.z() + 200L;
            long distance = dx * dx + dz * dz;
            assertTrue(distance >= 500L * 500 && distance <= 5000L * 5000, point::toString);
        }
    }

    @Test
    void samplesSpreadByAreaNotRadius() {
        Annulus annulus = new Annulus(0, 0, 0, 1000, WORLD);
        SplittableRandom random = new SplittableRandom(7);
        int inner = 0;
        int total = 20_000;
        for (int i = 0; i < total; i++) {
            Candidate point = annulus.sample(random, 8).orElseThrow();
            if ((long) point.x() * point.x() + (long) point.z() * point.z() <= 500L * 500) inner++;
        }
        assertEquals(0.25, inner / (double) total, 0.02);
    }

    @Test
    void respectsSmallBorder() {
        Bounds border = new Bounds(-300, -300, 300, 300);
        Annulus annulus = new Annulus(0, 0, 200, 5000, border);
        SplittableRandom random = new SplittableRandom(3);
        for (int i = 0; i < 2000; i++) {
            Candidate point = annulus.sample(random, 64).orElseThrow();
            assertTrue(border.contains(point.x(), point.z()), point::toString);
            assertTrue(annulus.contains(point.x(), point.z()));
        }
    }

    @Test
    void emptyWhenBorderInsideHole() {
        Annulus annulus = new Annulus(0, 0, 1000, 5000, new Bounds(-200, -200, 200, 200));
        assertFalse(annulus.reachable());
        assertEquals(Optional.empty(), annulus.sample(new SplittableRandom(1), 100));
    }

    @Test
    void emptyWhenBorderOutOfReach() {
        Annulus annulus = new Annulus(0, 0, 10, 100, new Bounds(1000, 1000, 2000, 2000));
        assertFalse(annulus.reachable());
        assertEquals(Optional.empty(), annulus.sample(new SplittableRandom(1), 100));
    }

    @Test
    void touchesDetectsRingOverlap() {
        Annulus annulus = new Annulus(0, 0, 100, 200, WORLD);
        assertFalse(annulus.touches(new Bounds(-10, -10, 10, 10)));
        assertTrue(annulus.touches(new Bounds(150, 0, 160, 10)));
        assertFalse(annulus.touches(new Bounds(300, 300, 400, 400)));
    }

    @Test
    void rejectsInvalidRadii() {
        assertThrows(IllegalArgumentException.class, () -> new Annulus(0, 0, 10, 10, WORLD));
        assertThrows(IllegalArgumentException.class, () -> new Annulus(0, 0, -1, 10, WORLD));
    }

    @Test
    void boundsShrinkInsideBorder() {
        Bounds bounds = Bounds.inside(-100.5, -50, 100, 50.5, 16);
        assertEquals(new Bounds(-84, -34, 83, 33), bounds);
        assertTrue(Bounds.inside(-10, -10, 10, 10, 16).empty());
        assertEquals(0, Bounds.inside(-10, -10, 10, 10, 16).area());
    }
}
