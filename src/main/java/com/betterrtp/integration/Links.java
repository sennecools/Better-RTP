package com.betterrtp.integration;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;

/** Optional soft integrations, resolved once by reflection: SimpleEconomy, Better Leveling and FTB Chunks. */
public final class Links {

    private final Payments payments;
    private final LevelSource levels;
    private final ClaimGuard claims;

    static final String SIMPLE_ECONOMY = "simpleeconomy";
    static final String BETTER_LEVELING = "betterleveling";
    static final String FTB_CHUNKS = "ftbchunks";

    /** Installation comes from ModList, so an installed mod whose API cannot be resolved fails closed. */
    public Links() {
        this(Links.class.getClassLoader(), Objects.requireNonNull(ModList.get(), "ModList is not ready"));
    }

    private Links(ClassLoader loader, ModList mods) {
        this(new Payments(SimpleEconomyGateway.load(loader, mods.isLoaded(SIMPLE_ECONOMY))),
                LevelSource.load(loader, mods.isLoaded(BETTER_LEVELING)),
                ClaimGuard.load(loader, mods.isLoaded(FTB_CHUNKS)));
    }

    Links(Payments payments, LevelSource levels, ClaimGuard claims) {
        this.payments = Objects.requireNonNull(payments, "payments");
        this.levels = Objects.requireNonNull(levels, "levels");
        this.claims = Objects.requireNonNull(claims, "claims");
    }

    /** True when an economy is installed; when false every price is free. */
    public boolean economy() {
        return payments.economy();
    }

    /** Better Leveling level, or 0 when absent or unknown. */
    public int level(UUID player) {
        return levels.level(Objects.requireNonNull(player, "player"));
    }

    public String format(long coins) {
        return payments.format(coins);
    }

    public CompletableFuture<String> balance(UUID player) {
        return payments.balance(player);
    }

    /** Balance preflight in whole coins without reserving anything; true when free or zero, false on any economy failure. */
    public CompletableFuture<Boolean> canAfford(UUID player, long coins) {
        return payments.canAfford(player, coins);
    }

    /** Charges whole coins once per request; true when paid, free or zero, false on any economy failure. */
    public CompletableFuture<Boolean> debit(UUID player, long coins, UUID request) {
        return payments.debit(player, coins, request);
    }

    /** Returns a debit of the same request; idempotent, true when refunded, free or zero. */
    public CompletableFuture<Boolean> refund(UUID player, long coins, UUID request) {
        return payments.refund(player, coins, request);
    }

    /** False inside any FTB Chunks claim, and for every position when FTB Chunks is installed but unreadable. */
    public boolean allowed(ServerLevel world, int blockX, int blockZ) {
        return claims.allowed(Objects.requireNonNull(world, "world"), blockX, blockZ);
    }
}
