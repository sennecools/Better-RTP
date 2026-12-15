package com.betterrtp.config;

import com.betterrtp.core.Destination;
import com.betterrtp.pricing.Patterns;
import com.betterrtp.pricing.Rate;
import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsTest {
    private static Destination structure(String id, String... tags) {
        return new Destination(Destination.Kind.STRUCTURE, id, Set.of(tags), "map", false);
    }

    private static Settings blacklisting(String... patterns) {
        Settings d = Settings.defaults();
        return new Settings(d.minRadius(), d.maxRadius(), d.samples(), d.warmupSeconds(), d.overrideRtp(),
                d.reductionPerLevel(), d.maxReduction(), d.random(), d.biome(), d.structure(), d.tiers(),
                new Patterns(Set.of(patterns)), d.iconOverrides());
    }

    @Test
    void defaultPrices() {
        Settings s = Settings.defaults();

        assertEquals(0, s.price(Destination.random()));
        assertEquals(25, s.price(new Destination(Destination.Kind.BIOME, "minecraft:plains", Set.of(), "map", false)));
        assertEquals(150, s.price(structure("minecraft:igloo")));
    }

    @Test
    void defaultTiersPriceRareStructures() {
        Settings s = Settings.defaults();

        for (String id : new String[]{"minecraft:stronghold", "minecraft:ancient_city", "minecraft:end_city",
                "minecraft:bastion_remnant", "minecraft:trial_chambers", "mod:boss_arena", "mod:sky_dungeon"}) {
            long price = s.price(structure(id));
            assertTrue(price >= 1000 && price <= 2500, id + " -> " + price);
        }
    }

    @Test
    void defaultCooldownsAreReducedByLevel() {
        Settings s = Settings.defaults();

        assertEquals(30, s.cooldown(Destination.random(), 0));
        assertEquals(15, s.cooldown(Destination.random(), 500));
        assertEquals(60, s.cooldown(structure("minecraft:igloo"), 100));
    }

    @Test
    void defaultsBlockNothingAndWarmUpThreeSeconds() {
        Settings s = Settings.defaults();

        assertFalse(s.blocked(Destination.random()));
        assertFalse(s.blocked(structure("minecraft:stronghold")));
        assertEquals(3, s.warmupSeconds());
        assertEquals(0.005, s.reductionPerLevel());
        assertEquals(0.5, s.maxReduction());
    }

    @Test
    void blacklistBlocksByIdTagAndWildcard() {
        Settings s = blacklisting("minecraft:stronghold", "#minecraft:village", "mod:*");

        assertTrue(s.blocked(structure("minecraft:stronghold")));
        assertTrue(s.blocked(structure("minecraft:village_plains", "minecraft:village")));
        assertTrue(s.blocked(structure("mod:anything")));
        assertFalse(s.blocked(structure("minecraft:igloo")));
    }

    @Test
    void matchingManyEntriesDoesNotRecompilePatterns() {
        String[] patterns = IntStream.range(0, 100).mapToObj(i -> "mod" + i + ":*_tower*").toArray(String[]::new);
        Settings s = blacklisting(patterns);
        List<Destination> entries = IntStream.range(0, 500).mapToObj(i -> structure("other:entry_" + i)).toList();
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

        long before = threads.getCurrentThreadAllocatedBytes();
        for (Destination entry : entries) {
            assertFalse(s.blocked(entry));
        }
        long perPattern = (threads.getCurrentThreadAllocatedBytes() - before) / (entries.size() * patterns.length);

        // A Matcher is a few hundred bytes; compiling a Pattern costs well over a kilobyte.
        assertTrue(perPattern < 600, perPattern + " bytes allocated per pattern check");
    }

    @Test
    void rejectsInvalidValues() {
        Settings d = Settings.defaults();
        Rate r = d.random();

        assertThrows(IllegalArgumentException.class, () -> new Settings(100, 100, 32, 3, false, 0.005, 0.5,
                r, r, r, d.tiers(), d.blacklist(), d.iconOverrides()));
        assertThrows(IllegalArgumentException.class, () -> new Settings(-1, 100, 32, 3, false, 0.005, 0.5,
                r, r, r, d.tiers(), d.blacklist(), d.iconOverrides()));
        assertThrows(IllegalArgumentException.class, () -> new Settings(0, 100, 0, 3, false, 0.005, 0.5,
                r, r, r, d.tiers(), d.blacklist(), d.iconOverrides()));
        assertThrows(IllegalArgumentException.class, () -> new Settings(0, 100, 32, -1, false, 0.005, 0.5,
                r, r, r, d.tiers(), d.blacklist(), d.iconOverrides()));
        assertThrows(IllegalArgumentException.class, () -> new Settings(0, 100, 32, 3, false, Double.NaN, 0.5,
                r, r, r, d.tiers(), d.blacklist(), d.iconOverrides()));
        assertThrows(IllegalArgumentException.class, () -> new Settings(0, 100, 32, 3, false, 0.005, 1.5,
                r, r, r, d.tiers(), d.blacklist(), d.iconOverrides()));
        assertThrows(IllegalArgumentException.class, () -> blacklisting("stronghold"));
    }
}
