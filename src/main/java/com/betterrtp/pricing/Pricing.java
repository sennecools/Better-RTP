package com.betterrtp.pricing;

import com.betterrtp.core.Destination;

import java.util.List;

public final class Pricing {
    private Pricing() {
    }

    public static Rate rate(Destination destination, Rate random, Rate biome, Rate structure, List<Tier> tiers) {
        return switch (destination.kind()) {
            case RANDOM -> random;
            case BIOME -> biome;
            case STRUCTURE -> tiers.stream()
                    .filter(tier -> tier.match().matches(destination))
                    .map(Tier::rate)
                    .findFirst()
                    .orElse(structure);
        };
    }
}
