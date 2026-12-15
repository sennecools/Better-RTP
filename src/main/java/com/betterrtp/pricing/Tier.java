package com.betterrtp.pricing;

import java.util.Objects;

public record Tier(String name, Rate rate, Patterns match) {
    public Tier {
        Objects.requireNonNull(rate, "rate");
        if (name.isBlank()) {
            throw new IllegalArgumentException("tier name must not be blank");
        }
        if (match.values().isEmpty()) {
            throw new IllegalArgumentException("tier " + name + " needs at least one match pattern");
        }
    }
}
