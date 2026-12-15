package com.betterrtp.pricing;

public record Rate(long price, int cooldownSeconds) {
    public Rate {
        if (price < 0) {
            throw new IllegalArgumentException("price must not be negative: " + price);
        }
        if (cooldownSeconds < 0) {
            throw new IllegalArgumentException("cooldown must not be negative: " + cooldownSeconds);
        }
    }
}
