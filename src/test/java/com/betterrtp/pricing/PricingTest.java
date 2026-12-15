package com.betterrtp.pricing;

import com.betterrtp.core.Destination;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PricingTest {
    private static final Rate RANDOM = new Rate(0, 30);
    private static final Rate BIOME = new Rate(25, 60);
    private static final Rate STRUCTURE = new Rate(150, 120);

    private static Destination of(Destination.Kind kind, String id, String... tags) {
        return new Destination(kind, id, Set.of(tags), "map", false);
    }

    private static Rate rate(Destination d, Tier... tiers) {
        return Pricing.rate(d, RANDOM, BIOME, STRUCTURE, List.of(tiers));
    }

    @Test
    void eachKindHasItsBaseRate() {
        assertEquals(RANDOM, rate(Destination.random()));
        assertEquals(BIOME, rate(of(Destination.Kind.BIOME, "minecraft:plains")));
        assertEquals(STRUCTURE, rate(of(Destination.Kind.STRUCTURE, "minecraft:igloo")));
    }

    @Test
    void firstMatchingTierWins() {
        Tier boss = new Tier("boss", new Rate(2500, 900), new Patterns(Set.of("*:*boss*")));
        Tier dungeon = new Tier("dungeon", new Rate(1000, 300), new Patterns(Set.of("*:*dungeon*")));

        assertEquals(boss.rate(), rate(of(Destination.Kind.STRUCTURE, "mod:boss_dungeon"), boss, dungeon));
        assertEquals(dungeon.rate(), rate(of(Destination.Kind.STRUCTURE, "mod:deep/old_dungeon"), boss, dungeon));
    }

    @Test
    void tiersDoNotApplyToBiomes() {
        Tier all = new Tier("all", new Rate(2500, 900), new Patterns(Set.of("*")));

        assertEquals(BIOME, rate(of(Destination.Kind.BIOME, "minecraft:plains"), all));
    }

    @Test
    void hashPatternsMatchTagsOnly() {
        Destination tagged = of(Destination.Kind.STRUCTURE, "mod:hut", "minecraft:village");

        assertTrue(new Patterns(Set.of("#minecraft:village")).matches(tagged));
        assertFalse(new Patterns(Set.of("minecraft:village")).matches(tagged));
        assertFalse(new Patterns(Set.of("#mod:hut")).matches(tagged));
    }

    @Test
    void wildcardsAreTheOnlySpecialCharacter() {
        assertFalse(new Patterns(Set.of("mod:a.b")).matches(of(Destination.Kind.STRUCTURE, "mod:axb")));
    }

    @Test
    void rejectsPatternsThatCanNeverMatch() {
        for (String bad : List.of("", "stronghold", "Minecraft:Stronghold", "#", "minecraft: igloo")) {
            assertThrows(IllegalArgumentException.class,
                    () -> new Patterns(Set.of(bad)), bad);
        }
    }

    @Test
    void rejectsTiersWithoutPatterns() {
        assertThrows(IllegalArgumentException.class, () -> new Tier("t", STRUCTURE, new Patterns(Set.of())));
    }

    @Test
    void rejectsNegativeRates() {
        assertThrows(IllegalArgumentException.class, () -> new Rate(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> new Rate(0, -1));
    }
}
