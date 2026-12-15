package com.betterrtp.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ReflectionBridgeTest {

    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID REQUEST = UUID.fromString("00000000-0000-0000-0000-0000000000bb");
    private static final ClassLoader EMPTY = new ClassLoader(null) {
    };

    @AfterEach
    void reset() {
        FakeEconomy.current = null;
        FakeLeveling.views.clear();
        FakeLeveling.fail = false;
    }

    @Test
    void readsScaleFromTheFormattedSmallestUnit() {
        assertEquals(100, SimpleEconomyGateway.scaleOf("0.01 coins"));
        assertEquals(1, SimpleEconomyGateway.scaleOf("1 coin"));
        assertEquals(1, SimpleEconomyGateway.scaleOf("$1"));
        assertEquals(1_000_000, SimpleEconomyGateway.scaleOf("0.000001 gems"));
        assertEquals(10, SimpleEconomyGateway.scaleOf("0.1 G"));
        assertEquals(1000, SimpleEconomyGateway.scaleOf("€0.001"));
        assertThrows(IllegalStateException.class, () -> SimpleEconomyGateway.scaleOf("0.02 coins"));
        assertThrows(IllegalStateException.class, () -> SimpleEconomyGateway.scaleOf("1 x1"));
        assertThrows(IllegalStateException.class, () -> SimpleEconomyGateway.scaleOf("coins"));
    }

    @Test
    void notInstalledModsAreAbsentEvenWhenClassesResolve() {
        ClassLoader own = ReflectionBridgeTest.class.getClassLoader();
        assertSame(EconomyGateway.ABSENT, SimpleEconomyGateway.load(own, false));
        assertSame(LevelSource.ABSENT, LevelSource.load(own, false));
        assertTrue(ClaimGuard.load(own, false).allowed(null, 0, 0));
        assertTrue(new Payments(SimpleEconomyGateway.load(own, false)).debit(PLAYER, 25, REQUEST).join());
    }

    @Test
    void installedEconomyWithoutApiFailsClosed() {
        EconomyGateway gateway = SimpleEconomyGateway.load(EMPTY, true);
        Payments payments = new Payments(gateway);
        assertTrue(payments.economy());
        assertFalse(payments.debit(PLAYER, 25, REQUEST).join());
        assertFalse(payments.refund(PLAYER, 25, REQUEST).join());
        assertFalse(payments.canAfford(PLAYER, 25).join());
        assertTrue(payments.debit(PLAYER, 0, REQUEST).join());
        assertThrows(IllegalStateException.class, gateway::scale);
    }

    @Test
    void installedClaimsWithoutApiDenyEverywhere() {
        ClaimGuard guard = ClaimGuard.load(EMPTY, true);
        assertFalse(guard.allowed(null, 0, 0));
        assertFalse(guard.allowed(null, 12_345, -6_789));
    }

    @Test
    void installedLevelingWithoutApiReadsZero() {
        assertEquals(0, LevelSource.load(EMPTY, true).level(PLAYER));
    }

    @Test
    void reflectiveDebitAndRefundRoundTrip() throws Exception {
        FakeEconomy economy = new FakeEconomy(10_000);
        FakeEconomy.current = economy;
        Payments payments = new Payments(new SimpleEconomyGateway(FakeEconomy.class, FakeResult.class));

        assertTrue(payments.canAfford(PLAYER, 100).join());
        assertFalse(payments.canAfford(PLAYER, 101).join());
        assertTrue(payments.debit(PLAYER, 25, REQUEST).join());
        assertTrue(payments.debit(PLAYER, 25, REQUEST).join());
        assertEquals(7_500, economy.balance);
        assertFalse(payments.canAfford(PLAYER, 76).join());
        assertEquals("betterrtp:" + PLAYER + ":" + REQUEST + ":debit", economy.lastKey);

        assertTrue(payments.refund(PLAYER, 25, REQUEST).join());
        assertTrue(payments.refund(PLAYER, 25, REQUEST).join());
        assertEquals(10_000, economy.balance);
        assertEquals("betterrtp:" + PLAYER + ":" + REQUEST + ":refund", economy.lastKey);

        assertEquals("25.00 coins", payments.format(25));
        assertEquals("100.00 coins", payments.balance(PLAYER).join());
    }

    @Test
    void reflectiveRejectionAndStoppedEconomyFail() throws Exception {
        Payments payments = new Payments(new SimpleEconomyGateway(FakeEconomy.class, FakeResult.class));
        assertTrue(payments.economy());
        assertFalse(payments.debit(PLAYER, 25, REQUEST).join());
        assertFalse(payments.canAfford(PLAYER, 1).join());

        FakeEconomy.current = new FakeEconomy(100);
        assertFalse(payments.debit(PLAYER, 25, REQUEST).join());
        assertEquals(100, FakeEconomy.current.balance);

        FakeEconomy.current.throwOnWrite = true;
        assertFalse(payments.debit(PLAYER, 1, REQUEST).join());
    }

    @Test
    void incompatibleEconomyApiIsRejectedAtLoad() {
        assertThrows(NoSuchMethodException.class, () -> new SimpleEconomyGateway(Object.class, FakeResult.class));
    }

    @Test
    void reflectiveLevelLookup() throws Exception {
        LevelSource levels = LevelSource.of(FakeLeveling.class, FakeView.class);
        assertEquals(0, levels.level(PLAYER));
        FakeLeveling.views.put(PLAYER, new FakeView(17));
        assertEquals(17, levels.level(PLAYER));
        FakeLeveling.fail = true;
        assertEquals(0, levels.level(PLAYER));
    }

    public enum FakeStatus { SUCCESS, INSUFFICIENT_FUNDS, IDEMPOTENCY_CONFLICT }

    public enum FakeType { DEPOSIT, WITHDRAW }

    public record FakeResult(FakeStatus status, Optional<UUID> transactionId, FakeType type, long amount, boolean replayed) {
    }

    public static final class FakeEconomy {

        static FakeEconomy current;

        long balance;
        String lastKey;
        boolean throwOnWrite;
        private final Map<String, FakeResult> keys = new HashMap<>();

        FakeEconomy(long balance) {
            this.balance = balance;
        }

        public static Optional<FakeEconomy> getIfAvailable() {
            return Optional.ofNullable(current);
        }

        public long getBalance(UUID player) {
            return balance;
        }

        public String format(long amount) {
            return String.format("%d.%02d coins", amount / 100, amount % 100);
        }

        public CompletableFuture<FakeResult> withdraw(UUID player, long amount, String reason, String key) {
            return write(FakeType.WITHDRAW, -amount, amount, key);
        }

        public CompletableFuture<FakeResult> deposit(UUID player, long amount, String reason, String key) {
            return write(FakeType.DEPOSIT, amount, amount, key);
        }

        private CompletableFuture<FakeResult> write(FakeType type, long delta, long amount, String key) {
            if (throwOnWrite) {
                throw new IllegalStateException("boom");
            }
            lastKey = key;
            FakeResult previous = keys.get(key);
            if (previous != null) {
                return CompletableFuture.completedFuture(previous.type() == type && previous.amount() == amount
                        ? new FakeResult(FakeStatus.SUCCESS, previous.transactionId(), type, amount, true)
                        : new FakeResult(FakeStatus.IDEMPOTENCY_CONFLICT, Optional.empty(), type, amount, false));
            }
            if (balance + delta < 0) {
                return CompletableFuture.completedFuture(
                        new FakeResult(FakeStatus.INSUFFICIENT_FUNDS, Optional.empty(), type, amount, false));
            }
            balance += delta;
            FakeResult done = new FakeResult(FakeStatus.SUCCESS, Optional.of(UUID.randomUUID()), type, amount, false);
            keys.put(key, done);
            return CompletableFuture.completedFuture(done);
        }
    }

    public record FakeView(int level) {
    }

    public static final class FakeLeveling {

        static final Map<UUID, FakeView> views = new HashMap<>();
        static boolean fail;

        public static Optional<FakeView> getProgressionView(UUID player) {
            if (fail) {
                throw new IllegalStateException("stopped");
            }
            return Optional.ofNullable(views.get(player));
        }
    }
}
