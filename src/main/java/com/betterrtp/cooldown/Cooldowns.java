package com.betterrtp.cooldown;

public final class Cooldowns {
    private Cooldowns() {
    }

    public static int reduced(int baseSeconds, int level, double reductionPerLevel, double maxReduction) {
        double reduction = Math.min(maxReduction, Math.max(0, level) * reductionPerLevel);
        // The epsilon keeps binary rounding noise from adding a whole second.
        return (int) Math.ceil(baseSeconds * (1 - reduction) - 1e-6);
    }
}
