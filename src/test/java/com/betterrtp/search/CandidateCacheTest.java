package com.betterrtp.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class CandidateCacheTest {
    private final AtomicLong now = new AtomicLong();
    private final CandidateCache<Candidate> cache = new CandidateCache<>(Duration.ofSeconds(10), 2, now::get);
    private final CandidateCache.Key overworld = new CandidateCache.Key("minecraft:overworld", "a");

    @Test
    void pollsInOrderAndDrains() {
        cache.put(overworld, List.of(new Candidate(1, 1), new Candidate(2, 2)));
        assertEquals(Optional.of(new Candidate(1, 1)), cache.poll(overworld));
        assertEquals(Optional.of(new Candidate(2, 2)), cache.poll(overworld));
        assertEquals(Optional.empty(), cache.poll(overworld));
        assertFalse(cache.exhausted(overworld));
    }

    @Test
    void emptyPoolMeansExhaustedUntilExpiry() {
        cache.put(overworld, List.of());
        assertTrue(cache.exhausted(overworld));
        now.addAndGet(Duration.ofSeconds(10).toNanos());
        assertFalse(cache.exhausted(overworld));
    }

    @Test
    void entriesExpire() {
        cache.put(overworld, List.of(new Candidate(1, 1)));
        now.addAndGet(Duration.ofSeconds(11).toNanos());
        assertEquals(Optional.empty(), cache.poll(overworld));
        assertEquals(0, cache.size());
    }

    @Test
    void evictsLeastRecentlyUsed() {
        CandidateCache.Key b = new CandidateCache.Key("minecraft:overworld", "b");
        CandidateCache.Key c = new CandidateCache.Key("minecraft:overworld", "c");
        cache.put(overworld, List.of(new Candidate(1, 1), new Candidate(9, 9)));
        cache.put(b, List.of(new Candidate(2, 2)));
        cache.poll(overworld);
        cache.put(c, List.of(new Candidate(3, 3)));
        assertEquals(Optional.of(new Candidate(9, 9)), cache.poll(overworld));
        assertEquals(Optional.empty(), cache.poll(b));
        assertEquals(Optional.of(new Candidate(3, 3)), cache.poll(c));
    }

    @Test
    void invalidatesOnlyThatWorld() {
        CandidateCache.Key nether = new CandidateCache.Key("minecraft:the_nether", "a");
        cache.put(overworld, List.of(new Candidate(1, 1)));
        cache.put(nether, List.of(new Candidate(2, 2)));
        cache.invalidate("minecraft:overworld");
        assertEquals(Optional.empty(), cache.poll(overworld));
        assertEquals(Optional.of(new Candidate(2, 2)), cache.poll(nether));
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThrows(IllegalArgumentException.class, () -> new CandidateCache<>(Duration.ZERO, 1, now::get));
        assertThrows(IllegalArgumentException.class, () -> new CandidateCache<>(Duration.ofSeconds(1), 0, now::get));
    }
}
