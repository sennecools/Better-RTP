package com.betterrtp.config;

import com.betterrtp.cooldown.Cooldowns;
import com.betterrtp.core.Destination;
import com.betterrtp.pricing.Patterns;
import com.betterrtp.pricing.Pricing;
import com.betterrtp.pricing.Rate;
import com.betterrtp.pricing.Tier;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

public record Settings(
        int minRadius,
        int maxRadius,
        int samples,
        int warmupSeconds,
        boolean overrideRtp,
        double reductionPerLevel,
        double maxReduction,
        Rate random,
        Rate biome,
        Rate structure,
        List<Tier> tiers,
        Patterns blacklist,
        Map<String, String> iconOverrides) {

    private static final int WORLD_LIMIT = 29_999_984;
    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    public Settings {
        require(minRadius >= 0 && maxRadius > minRadius && maxRadius <= WORLD_LIMIT,
                "radius must satisfy 0 <= minRadius < maxRadius <= " + WORLD_LIMIT);
        require(samples >= 1 && samples <= 1024, "samples must be within 1..1024");
        require(warmupSeconds >= 0 && warmupSeconds <= 3600, "warmupSeconds must be within 0..3600");
        require(reductionPerLevel >= 0 && reductionPerLevel <= 1, "reductionPerLevel must be within 0..1");
        require(maxReduction >= 0 && maxReduction <= 1, "maxReduction must be within 0..1");
        Objects.requireNonNull(random, "random");
        Objects.requireNonNull(biome, "biome");
        Objects.requireNonNull(structure, "structure");
        tiers = List.copyOf(tiers);
        require(tiers.stream().map(Tier::name).distinct().count() == tiers.size(), "tier names must be unique");
        Objects.requireNonNull(blacklist, "blacklist");
        iconOverrides = Map.copyOf(iconOverrides);
        iconOverrides.forEach((destination, item) -> require(ID.matcher(destination).matches()
                        && ID.matcher(item).matches(),
                "iconOverrides must map namespace:id to namespace:item, got " + destination + " -> " + item));
    }

    public static Settings defaults() {
        return new Settings(500, 5000, 32, 3, false, 0.005, 0.5,
                new Rate(0, 30),
                new Rate(25, 60),
                new Rate(150, 120),
                List.of(
                        new Tier("end_city", new Rate(2500, 900), new Patterns(Set.of("minecraft:end_city"))),
                        new Tier("ancient_city", new Rate(2500, 900), new Patterns(Set.of("minecraft:ancient_city"))),
                        new Tier("stronghold", new Rate(2000, 600), new Patterns(Set.of("minecraft:stronghold"))),
                        new Tier("bastion", new Rate(1500, 600), new Patterns(Set.of("minecraft:bastion_remnant"))),
                        new Tier("trial_chambers", new Rate(1000, 300), new Patterns(Set.of("minecraft:trial_chambers"))),
                        new Tier("modded_boss", new Rate(2500, 900), new Patterns(Set.of("*:*boss*"))),
                        new Tier("modded_dungeon", new Rate(1000, 300), new Patterns(Set.of("*:*dungeon*")))),
                new Patterns(Set.of()),
                Map.of());
    }

    public long price(Destination destination) {
        return rate(destination).price();
    }

    public boolean blocked(Destination destination) {
        return blacklist.matches(destination);
    }

    public int cooldown(Destination destination, int level) {
        return Cooldowns.reduced(rate(destination).cooldownSeconds(), level, reductionPerLevel, maxReduction);
    }

    private Rate rate(Destination destination) {
        return Pricing.rate(destination, random, biome, structure, tiers);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
