package com.betterrtp.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.betterrtp.core.Destination.Kind;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DestinationTest {
    private static Destination biome(String id) {
        return new Destination(Kind.BIOME, id, Set.of(), "grass_block", false);
    }

    @Test
    void nameIsHumanReadable() {
        assertEquals("Snowy Taiga", biome("minecraft:snowy_taiga").name());
        assertEquals("Cave Andesite Caves", biome("terralith:cave/andesite_caves").name());
        assertEquals("Random", Destination.random().name());
    }

    @Test
    void randomIsAPlainLandDestination() {
        Destination random = Destination.random();
        assertEquals(Kind.RANDOM, random.kind());
        assertTrue(random.tags().isEmpty());
        assertFalse(random.ocean());
    }

    @Test
    void matchesHumanNamesAndNamespacedPaths() {
        Destination destination = biome("terralith:snowy_maple_forest");
        assertTrue(destination.matches("Maple Forest"));
        assertTrue(destination.matches("forest snowy"));
        assertTrue(destination.matches("snowy_maple"));
        assertTrue(destination.matches("terralith:snowy"));
        assertTrue(destination.matches("  TERRALITH  "));
        assertTrue(destination.matches(""));
        assertFalse(destination.matches("desert"));
        assertFalse(destination.matches("maple desert"));
    }

    @Test
    void tagsAreCopiedAndImmutable() {
        Set<String> tags = new HashSet<>(Set.of("minecraft:is_forest"));
        Destination destination = new Destination(Kind.BIOME, "minecraft:forest", tags, "oak_sapling", false);
        tags.clear();
        assertEquals(Set.of("minecraft:is_forest"), destination.tags());
        assertThrows(UnsupportedOperationException.class, () -> destination.tags().clear());
    }
}
