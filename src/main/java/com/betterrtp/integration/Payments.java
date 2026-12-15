package com.betterrtp.integration;

import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Whole-coin charges over an economy: free when none is installed, fail closed when one is installed but misbehaves. */
final class Payments {

    static final String DEBIT_REASON = "Better-RTP teleport";
    static final String REFUND_REASON = "Better-RTP teleport refund";

    private final EconomyGateway economy;

    Payments(EconomyGateway economy) {
        this.economy = Objects.requireNonNull(economy, "economy");
    }

    boolean economy() {
        return economy.installed();
    }

    String format(long coins) {
        if (economy.installed()) {
            try {
                return economy.format(Math.multiplyExact(coins, economy.scale()));
            } catch (RuntimeException unavailable) {
                return plain(coins);
            }
        }
        return plain(coins);
    }

    CompletableFuture<String> balance(UUID player) {
        Objects.requireNonNull(player, "player");
        if (!economy.installed()) {
            return CompletableFuture.completedFuture(plain(0));
        }
        try {
            return CompletableFuture.completedFuture(economy.format(economy.balance(player)));
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    /** Preflight only: no reservation, the debit stays authoritative. */
    CompletableFuture<Boolean> canAfford(UUID player, long coins) {
        Objects.requireNonNull(player, "player");
        requireNonNegative(coins);
        if (coins == 0 || !economy.installed()) {
            return CompletableFuture.completedFuture(true);
        }
        try {
            return CompletableFuture.completedFuture(economy.balance(player) >= Math.multiplyExact(coins, economy.scale()));
        } catch (RuntimeException unavailable) {
            return CompletableFuture.completedFuture(false);
        }
    }

    CompletableFuture<Boolean> debit(UUID player, long coins, UUID request) {
        return charge(player, coins, request, true);
    }

    CompletableFuture<Boolean> refund(UUID player, long coins, UUID request) {
        return charge(player, coins, request, false);
    }

    static String key(UUID player, UUID request, boolean debit) {
        return "betterrtp:" + player + ":" + request + (debit ? ":debit" : ":refund");
    }

    private CompletableFuture<Boolean> charge(UUID player, long coins, UUID request, boolean debit) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(request, "request");
        requireNonNegative(coins);
        if (coins == 0 || !economy.installed()) {
            return CompletableFuture.completedFuture(true);
        }
        long minor;
        CompletableFuture<EconomyGateway.Outcome> pending;
        try {
            minor = Math.multiplyExact(coins, economy.scale());
            String key = key(player, request, debit);
            pending = debit
                    ? economy.withdraw(player, minor, DEBIT_REASON, key)
                    : economy.deposit(player, minor, REFUND_REASON, key);
        } catch (RuntimeException e) {
            return CompletableFuture.completedFuture(false);
        }
        String expectedType = debit ? "WITHDRAW" : "DEPOSIT";
        return pending.handle((outcome, error) -> error == null
                && outcome != null
                && "SUCCESS".equals(outcome.status())
                && expectedType.equals(outcome.type())
                && outcome.amount() == minor);
    }

    private static void requireNonNegative(long coins) {
        if (coins < 0) {
            throw new IllegalArgumentException("coins must not be negative: " + coins);
        }
    }

    private static String plain(long coins) {
        return coins + (coins == 1 ? " coin" : " coins");
    }
}
