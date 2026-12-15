package com.betterrtp.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;

class PaymentsTest {

    private static final UUID PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID REQUEST = UUID.fromString("00000000-0000-0000-0000-0000000000aa");

    @Test
    void absentEconomyIsFree() {
        Payments payments = new Payments(EconomyGateway.ABSENT);
        assertFalse(payments.economy());
        assertTrue(payments.debit(PLAYER, 500, REQUEST).join());
        assertTrue(payments.refund(PLAYER, 500, REQUEST).join());
        assertEquals("5 coins", payments.format(5));
        assertEquals("1 coin", payments.format(1));
        assertEquals("0 coins", payments.balance(PLAYER).join());
    }

    @Test
    void debitWithdrawsWholeCoinsInMinorUnitsWithStableKey() {
        Ledger ledger = new Ledger(100, 10_000);
        Payments payments = new Payments(ledger);
        assertTrue(payments.economy());
        assertTrue(payments.debit(PLAYER, 25, REQUEST).join());
        assertEquals(7_500, ledger.balance(PLAYER));
        Call call = ledger.calls.getFirst();
        assertEquals("WITHDRAW", call.type);
        assertEquals(2_500, call.minor);
        assertEquals(Payments.DEBIT_REASON, call.reason);
        assertEquals("betterrtp:" + PLAYER + ":" + REQUEST + ":debit", call.key);
        assertTrue(call.key.matches("[A-Za-z0-9._:/-]{1,128}"));
    }

    @Test
    void retriedDebitIsChargedOnce() {
        Ledger ledger = new Ledger(100, 10_000);
        Payments payments = new Payments(ledger);
        assertTrue(payments.debit(PLAYER, 25, REQUEST).join());
        assertTrue(payments.debit(PLAYER, 25, REQUEST).join());
        assertEquals(7_500, ledger.balance(PLAYER));
        assertEquals(ledger.calls.get(0).key, ledger.calls.get(1).key);
    }

    @Test
    void refundUsesADistinctKeyAndIsIdempotent() {
        Ledger ledger = new Ledger(100, 10_000);
        Payments payments = new Payments(ledger);
        assertTrue(payments.debit(PLAYER, 25, REQUEST).join());
        assertTrue(payments.refund(PLAYER, 25, REQUEST).join());
        assertTrue(payments.refund(PLAYER, 25, REQUEST).join());
        assertEquals(10_000, ledger.balance(PLAYER));
        Call refund = ledger.calls.get(1);
        assertEquals("DEPOSIT", refund.type);
        assertEquals(Payments.REFUND_REASON, refund.reason);
        assertEquals("betterrtp:" + PLAYER + ":" + REQUEST + ":refund", refund.key);
        assertNotEquals(ledger.calls.get(0).key, refund.key);
    }

    @Test
    void keysDifferPerRequestAndPlayer() {
        UUID other = UUID.randomUUID();
        assertNotEquals(Payments.key(PLAYER, REQUEST, true), Payments.key(PLAYER, other, true));
        assertNotEquals(Payments.key(PLAYER, REQUEST, true), Payments.key(other, REQUEST, true));
        assertEquals(Payments.key(PLAYER, REQUEST, false), Payments.key(PLAYER, REQUEST, false));
    }

    @Test
    void canAffordComparesBalanceInMinorUnits() {
        Ledger ledger = new Ledger(100, 2_500);
        Payments payments = new Payments(ledger);
        assertTrue(payments.canAfford(PLAYER, 25).join());
        assertFalse(payments.canAfford(PLAYER, 26).join());
        assertTrue(payments.canAfford(PLAYER, 0).join());
        assertFalse(payments.canAfford(UUID.randomUUID(), 1).join());
        assertTrue(ledger.calls.isEmpty());
        assertEquals(2_500, ledger.balance(PLAYER));
    }

    @Test
    void canAffordIsAPreflightNotAReservation() {
        Ledger ledger = new Ledger(100, 2_500);
        Payments payments = new Payments(ledger);
        assertTrue(payments.canAfford(PLAYER, 25).join());
        assertTrue(payments.debit(PLAYER, 25, REQUEST).join());
        assertFalse(payments.canAfford(PLAYER, 25).join());
        assertFalse(payments.debit(PLAYER, 25, UUID.randomUUID()).join());
    }

    @Test
    void canAffordFreeWithoutEconomyAndFailsClosedOtherwise() {
        assertTrue(new Payments(EconomyGateway.ABSENT).canAfford(PLAYER, 1_000_000).join());

        Ledger stopped = new Ledger(100, 10_000);
        stopped.running = false;
        assertFalse(new Payments(stopped).canAfford(PLAYER, 1).join());
        assertFalse(new Payments(new Ledger(100, Long.MAX_VALUE)).canAfford(PLAYER, Long.MAX_VALUE / 10).join());
        assertThrows(IllegalArgumentException.class, () -> new Payments(stopped).canAfford(PLAYER, -1));
    }

    @Test
    void insufficientFundsFails() {
        Ledger ledger = new Ledger(100, 1_000);
        assertFalse(new Payments(ledger).debit(PLAYER, 25, REQUEST).join());
        assertEquals(1_000, ledger.balance(PLAYER));
    }

    @Test
    void zeroCostNeverTouchesTheLedger() {
        Ledger ledger = new Ledger(100, 0);
        assertTrue(new Payments(ledger).debit(PLAYER, 0, REQUEST).join());
        assertTrue(new Payments(ledger).refund(PLAYER, 0, REQUEST).join());
        assertTrue(ledger.calls.isEmpty());
    }

    @Test
    void negativeAmountIsRejected() {
        Payments payments = new Payments(new Ledger(1, 0));
        assertThrows(IllegalArgumentException.class, () -> payments.debit(PLAYER, -1, REQUEST));
        assertThrows(IllegalArgumentException.class, () -> payments.refund(PLAYER, -1, REQUEST));
    }

    @Test
    void wrongAmountTypeOrStatusFailsClosed() {
        assertFalse(answering(new EconomyGateway.Outcome("SUCCESS", "WITHDRAW", 2_499)).debit(PLAYER, 25, REQUEST).join());
        assertFalse(answering(new EconomyGateway.Outcome("SUCCESS", "DEPOSIT", 2_500)).debit(PLAYER, 25, REQUEST).join());
        assertFalse(answering(new EconomyGateway.Outcome("BUSY", "WITHDRAW", 2_500)).debit(PLAYER, 25, REQUEST).join());
        assertFalse(answering(new EconomyGateway.Outcome("IDEMPOTENCY_CONFLICT", "DEPOSIT", 2_500)).refund(PLAYER, 25, REQUEST).join());
        assertFalse(answering(new EconomyGateway.Outcome("SUCCESS", "WITHDRAW", 2_500)).refund(PLAYER, 25, REQUEST).join());
        assertTrue(answering(new EconomyGateway.Outcome("SUCCESS", "DEPOSIT", 2_500)).refund(PLAYER, 25, REQUEST).join());
    }

    @Test
    void installedButFailingEconomyFailsClosed() {
        Ledger stopped = new Ledger(100, 10_000);
        stopped.running = false;
        Payments payments = new Payments(stopped);
        assertTrue(payments.economy());
        assertFalse(payments.debit(PLAYER, 25, REQUEST).join());
        assertFalse(payments.refund(PLAYER, 25, REQUEST).join());
        assertThrows(CompletionException.class, () -> payments.balance(PLAYER).join());

        Ledger exploding = new Ledger(100, 10_000);
        exploding.failWrites = true;
        assertFalse(new Payments(exploding).debit(PLAYER, 25, REQUEST).join());
    }

    @Test
    void overflowingPriceFails() {
        assertFalse(new Payments(new Ledger(100, 0)).debit(PLAYER, Long.MAX_VALUE / 10, REQUEST).join());
    }

    @Test
    void formatsThroughTheEconomy() {
        Payments payments = new Payments(new Ledger(100, 12_345));
        assertEquals("minor:2500", payments.format(25));
        assertEquals("minor:12345", payments.balance(PLAYER).join());
    }

    private static Payments answering(EconomyGateway.Outcome outcome) {
        Ledger ledger = new Ledger(100, 0);
        ledger.forced = outcome;
        return new Payments(ledger);
    }

    private record Call(String type, long minor, String reason, String key) {
    }

    private static final class Ledger implements EconomyGateway {

        private final long scale;
        private final Map<UUID, Long> balances = new HashMap<>();
        private final Map<String, Outcome> committed = new HashMap<>();
        final List<Call> calls = new ArrayList<>();
        boolean running = true;
        boolean failWrites;
        Outcome forced;

        Ledger(long scale, long startMinor) {
            this.scale = scale;
            balances.put(PLAYER, startMinor);
        }

        @Override
        public boolean installed() {
            return true;
        }

        @Override
        public long scale() {
            requireRunning();
            return scale;
        }

        @Override
        public String format(long minor) {
            requireRunning();
            return "minor:" + minor;
        }

        @Override
        public long balance(UUID player) {
            requireRunning();
            return balances.getOrDefault(player, 0L);
        }

        @Override
        public CompletableFuture<Outcome> withdraw(UUID player, long minor, String reason, String key) {
            return write("WITHDRAW", -minor, player, minor, reason, key);
        }

        @Override
        public CompletableFuture<Outcome> deposit(UUID player, long minor, String reason, String key) {
            return write("DEPOSIT", minor, player, minor, reason, key);
        }

        private CompletableFuture<Outcome> write(String type, long delta, UUID player, long minor, String reason, String key) {
            requireRunning();
            calls.add(new Call(type, minor, reason, key));
            if (failWrites) {
                return CompletableFuture.failedFuture(new IllegalStateException("storage failed"));
            }
            if (forced != null) {
                return CompletableFuture.completedFuture(forced);
            }
            Outcome previous = committed.get(key);
            if (previous != null) {
                return CompletableFuture.completedFuture(previous.type().equals(type) && previous.amount() == minor
                        ? previous : new Outcome("IDEMPOTENCY_CONFLICT", type, minor));
            }
            long next = balances.getOrDefault(player, 0L) + delta;
            if (next < 0) {
                return CompletableFuture.completedFuture(new Outcome("INSUFFICIENT_FUNDS", type, minor));
            }
            balances.put(player, next);
            Outcome done = new Outcome("SUCCESS", type, minor);
            committed.put(key, done);
            return CompletableFuture.completedFuture(done);
        }

        private void requireRunning() {
            if (!running) {
                throw new IllegalStateException("not running");
            }
        }
    }
}
