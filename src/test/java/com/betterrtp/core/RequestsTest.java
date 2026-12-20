package com.betterrtp.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.betterrtp.core.Requests.Admission;
import com.betterrtp.core.Requests.Breach;
import com.betterrtp.core.Requests.Outcome;
import com.betterrtp.core.Requests.Presence;
import com.betterrtp.core.Requests.Request;
import com.betterrtp.core.Requests.Stage;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class RequestsTest {

    private static final class FakeLedger implements Requests.Ledger {
        final List<CompletableFuture<Boolean>> debits = new CopyOnWriteArrayList<>();
        final List<UUID> refunds = new CopyOnWriteArrayList<>();

        @Override
        public CompletableFuture<Boolean> debit(UUID player, long coins, UUID request) {
            CompletableFuture<Boolean> f = new CompletableFuture<>();
            debits.add(f);
            return f;
        }

        @Override
        public CompletableFuture<Boolean> refund(UUID player, long coins, UUID request) {
            refunds.add(request);
            return CompletableFuture.completedFuture(true);
        }
    }

    private static final long FAIL_MS = 10_000;
    private final FakeLedger ledger = new FakeLedger();
    private final List<RuntimeException> crashes = new ArrayList<>();
    private final AtomicLong clock = new AtomicLong(1_000_000);
    private final Requests<String> requests = new Requests<>(ledger, clock::get, FAIL_MS, (r, e) -> crashes.add(e));
    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private ExecutorService pool;

    @AfterEach
    void shutdown() {
        if (pool != null) {
            pool.shutdownNow();
        }
    }

    private Request<String> begin(UUID player, long price) {
        return requests.begin(player, Destination.random(), price, false, "ctx").orElseThrow();
    }

    private Request<String> searching(UUID player, long price, boolean bypass) {
        Request<String> r = requests.begin(player, Destination.random(), price, bypass, "ctx").orElseThrow();
        assertTrue(requests.stage(r, Stage.SEARCHING));
        return r;
    }

    @Test
    void onlyOneLiveRequestPerPlayer() {
        Request<String> first = begin(alice, 0);
        assertTrue(requests.begin(alice, Destination.random(), 0, false, "x").isEmpty());
        assertTrue(requests.begin(bob, Destination.random(), 0, false, "x").isPresent());
        assertSame(first, requests.active(alice).orElseThrow());

        assertTrue(requests.finish(first, Outcome.FAILED));
        assertFalse(requests.live(first));
        assertTrue(first.closed());
        assertTrue(requests.begin(alice, Destination.random(), 0, false, "x").isPresent());
    }

    @Test
    void finishIsOnceOnly() {
        Request<String> r = begin(alice, 0);
        assertTrue(requests.finish(r, Outcome.SUCCESS));
        assertFalse(requests.finish(r, Outcome.CANCELLED));
        assertTrue(requests.cancel(alice).isEmpty());
        assertEquals(Stage.DONE, r.stage());
        assertFalse(requests.stage(r, Stage.SEARCHING));
    }

    @Test
    void awaitSettlesOnDrainOnly() {
        Request<String> r = begin(alice, 0);
        CompletableFuture<Integer> f = new CompletableFuture<>();
        AtomicReference<Integer> got = new AtomicReference<>();
        requests.await(r, f, got::set, e -> { });
        f.complete(7);
        assertEquals(null, got.get());
        requests.drain();
        assertEquals(7, got.get());
    }

    @Test
    void awaitDropsResultsForCancelledRequest() {
        Request<String> r = begin(alice, 0);
        CompletableFuture<Integer> f = new CompletableFuture<>();
        AtomicInteger calls = new AtomicInteger();
        requests.await(r, f, v -> calls.incrementAndGet(), e -> calls.incrementAndGet());
        requests.cancel(alice);
        f.complete(1);
        requests.drain();
        assertEquals(0, calls.get());
    }

    @Test
    void awaitDropsResultsForSupersededRequest() {
        Request<String> old = begin(alice, 0);
        CompletableFuture<Integer> f = new CompletableFuture<>();
        AtomicInteger calls = new AtomicInteger();
        requests.await(old, f, v -> calls.incrementAndGet(), e -> calls.incrementAndGet());
        requests.cancel(alice);
        begin(alice, 0);
        f.complete(1);
        requests.drain();
        assertEquals(0, calls.get());
    }

    @Test
    void awaitRoutesErrors() {
        Request<String> r = begin(alice, 0);
        AtomicReference<Throwable> error = new AtomicReference<>();
        requests.await(r, CompletableFuture.failedFuture(new IllegalStateException("boom")), v -> { }, error::set);
        requests.drain();
        assertTrue(error.get() instanceof IllegalStateException);
    }

    @Test
    void crashingContinuationFailsAndRefunds() {
        Request<String> r = begin(alice, 50);
        requests.charge(r, () -> { throw new IllegalStateException("teleport"); }, () -> { });
        ledger.debits.get(0).complete(true);
        requests.drain();
        assertFalse(requests.live(r));
        assertEquals(1, crashes.size());
        assertTrue(r.refundRequested());
        assertEquals(List.of(r.id()), ledger.refunds);
    }

    @Test
    void successfulChargeIsKeptAfterSuccess() {
        Request<String> r = begin(alice, 50);
        AtomicInteger paid = new AtomicInteger();
        requests.charge(r, paid::incrementAndGet, () -> { });
        assertEquals(Stage.CHARGING, r.stage());
        ledger.debits.get(0).complete(true);
        requests.drain();
        assertEquals(1, paid.get());
        assertTrue(r.paid());
        assertTrue(requests.finish(r, Outcome.SUCCESS));
        requests.close();
        assertTrue(ledger.refunds.isEmpty());
    }

    @Test
    void chargeDebitsOnlyOnce() {
        Request<String> r = begin(alice, 50);
        requests.charge(r, () -> { }, () -> { });
        requests.charge(r, () -> { }, () -> { });
        assertEquals(1, ledger.debits.size());
    }

    @Test
    void freeRequestSkipsLedger() {
        Request<String> r = begin(alice, 0);
        AtomicInteger paid = new AtomicInteger();
        requests.charge(r, paid::incrementAndGet, () -> { });
        requests.drain();
        assertEquals(1, paid.get());
        requests.finish(r, Outcome.FAILED);
        assertTrue(ledger.debits.isEmpty());
        assertTrue(ledger.refunds.isEmpty());
    }

    @Test
    void declinedDebitNeverRefunds() {
        Request<String> r = begin(alice, 50);
        AtomicInteger declined = new AtomicInteger();
        requests.charge(r, () -> { }, declined::incrementAndGet);
        ledger.debits.get(0).complete(false);
        requests.drain();
        assertEquals(1, declined.get());
        requests.finish(r, Outcome.FAILED);
        assertTrue(ledger.refunds.isEmpty());
    }

    @Test
    void failedDebitFutureCountsAsDeclined() {
        Request<String> r = begin(alice, 50);
        AtomicInteger declined = new AtomicInteger();
        requests.charge(r, () -> { }, declined::incrementAndGet);
        ledger.debits.get(0).completeExceptionally(new RuntimeException("economy down"));
        requests.drain();
        assertEquals(1, declined.get());
        assertFalse(r.paid());
    }

    @Test
    void failureAfterPaymentRefundsOnce() {
        Request<String> r = begin(alice, 50);
        requests.charge(r, () -> requests.finish(r, Outcome.FAILED), () -> { });
        ledger.debits.get(0).complete(true);
        requests.drain();
        requests.cancel(alice);
        requests.close();
        assertEquals(List.of(r.id()), ledger.refunds);
    }

    @Test
    void cancelWhilePaidAwaitsDrainRefunds() {
        Request<String> r = begin(alice, 50);
        AtomicInteger paid = new AtomicInteger();
        requests.charge(r, paid::incrementAndGet, () -> { });
        ledger.debits.get(0).complete(true);
        requests.cancel(alice);
        requests.drain();
        assertEquals(0, paid.get());
        assertEquals(List.of(r.id()), ledger.refunds);
    }

    @Test
    void lateDebitSuccessAfterCancelIsRefunded() {
        Request<String> r = begin(alice, 50);
        AtomicInteger paid = new AtomicInteger();
        requests.charge(r, paid::incrementAndGet, () -> { });
        requests.cancel(alice);
        assertTrue(ledger.refunds.isEmpty());
        ledger.debits.get(0).complete(true);
        requests.drain();
        assertEquals(0, paid.get());
        assertEquals(List.of(r.id()), ledger.refunds);
    }

    @Test
    void lateDebitSuccessAfterCloseIsRefunded() {
        Request<String> r = begin(alice, 50);
        requests.charge(r, () -> { }, () -> { });
        requests.close();
        ledger.debits.get(0).complete(true);
        assertEquals(List.of(r.id()), ledger.refunds);
        assertTrue(requests.all().isEmpty());
    }

    @Test
    void racingCancelAndDebitRefundsExactlyOnce() throws InterruptedException {
        pool = Executors.newFixedThreadPool(8);
        int rounds = 2000;
        List<Request<String>> all = new ArrayList<>();
        CountDownLatch done = new CountDownLatch(rounds);
        for (int i = 0; i < rounds; i++) {
            UUID player = UUID.randomUUID();
            Request<String> r = requests.begin(player, Destination.random(), 10, false, "x").orElseThrow();
            all.add(r);
            requests.charge(r, () -> { }, () -> { });
            CompletableFuture<Boolean> debit = ledger.debits.get(i);
            CountDownLatch go = new CountDownLatch(1);
            pool.execute(() -> {
                try {
                    go.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                debit.complete(true);
                done.countDown();
            });
            go.countDown();
            requests.cancel(player);
        }
        assertTrue(done.await(30, TimeUnit.SECONDS));
        requests.drain();
        assertEquals(rounds, ledger.refunds.size());
        assertEquals(rounds, ledger.refunds.stream().distinct().count());
        assertTrue(all.stream().noneMatch(Request::paid));
    }

    @Test
    void ageCountsDrainsSinceStage() {
        Request<String> r = begin(alice, 0);
        requests.drain();
        requests.drain();
        assertEquals(2, requests.age(r));
        requests.stage(r, Stage.SEARCHING);
        assertEquals(0, requests.age(r));
    }

    @Test
    void cooldownCountsDownAndExpires() {
        requests.cooldown(alice, 10_000);
        clock.addAndGet(6_000);
        assertEquals(4_000, requests.remainingMillis(alice));
        clock.addAndGet(4_000);
        assertEquals(0, requests.remainingMillis(alice));
        assertEquals(0, requests.remainingMillis(bob));
    }

    @Test
    void admissionGuardsBusyAndCooldownButNotBypass() {
        assertEquals(Admission.OK, requests.admit(alice, false));
        begin(alice, 0);
        assertEquals(Admission.BUSY, requests.admit(alice, true));
        requests.cooldown(bob, 5_000);
        assertEquals(Admission.COOLDOWN, requests.admit(bob, false));
        assertTrue(requests.begin(bob, Destination.random(), 0, false, "x").isEmpty());
        assertEquals(Admission.OK, requests.admit(bob, true));
        assertTrue(requests.begin(bob, Destination.random(), 0, true, "x").isPresent());
    }

    @Test
    void failedSearchStartsFailureCooldown() {
        Request<String> r = searching(alice, 0, false);
        requests.finish(r, Outcome.FAILED);
        assertEquals(FAIL_MS, requests.remainingMillis(alice));
        assertEquals(Admission.COOLDOWN, requests.admit(alice, false));
    }

    @Test
    void failedWarmupHasNoFailureCooldown() {
        Request<String> r = begin(alice, 50);
        requests.finish(r, Outcome.FAILED);
        assertEquals(0, requests.remainingMillis(alice));
        assertEquals(Admission.OK, requests.admit(alice, false));
    }

    @Test
    void warmupCancelHasNoFailureCooldown() {
        begin(alice, 0);
        requests.cancel(alice);
        assertEquals(0, requests.remainingMillis(alice));
    }

    @Test
    void bypassAndSuccessHaveNoFailureCooldown() {
        requests.finish(searching(alice, 0, true), Outcome.FAILED);
        assertEquals(0, requests.remainingMillis(alice));
        requests.finish(searching(bob, 0, false), Outcome.SUCCESS);
        assertEquals(0, requests.remainingMillis(bob));
    }

    @Test
    void failureCooldownNeverShortensLongerCooldown() {
        requests.cooldown(alice, 60_000);
        Request<String> r = requests.begin(alice, Destination.random(), 0, true, "x").orElseThrow();
        requests.stage(r, Stage.SEARCHING);
        requests.finish(r, Outcome.FAILED);
        assertEquals(60_000, requests.remainingMillis(alice));
        UUID carol = UUID.randomUUID();
        requests.finish(searching(carol, 0, false), Outcome.FAILED);
        clock.addAndGet(1_000);
        requests.finish(searching(carol, 0, true), Outcome.FAILED);
        assertEquals(FAIL_MS - 1_000, requests.remainingMillis(carol));
    }

    @Test
    void breachChecksEntityLifeWorldThenMovement() {
        double tol = 0.25;
        assertEquals(Optional.empty(), Requests.breach(new Presence(true, true, true, 0.2), false, tol));
        assertEquals(Optional.of(Breach.GONE), Requests.breach(new Presence(false, false, false, 9), false, tol));
        assertEquals(Optional.of(Breach.DIED), Requests.breach(new Presence(true, false, false, 9), false, tol));
        assertEquals(Optional.of(Breach.WORLD), Requests.breach(new Presence(true, true, false, 9), false, tol));
        assertEquals(Optional.of(Breach.MOVED), Requests.breach(new Presence(true, true, true, 0.3), false, tol));
    }

    @Test
    void bypassIgnoresMovementOnly() {
        double tol = 0.25;
        assertEquals(Optional.empty(), Requests.breach(new Presence(true, true, true, 1e6), true, tol));
        assertEquals(Optional.of(Breach.GONE), Requests.breach(new Presence(false, true, true, 0), true, tol));
        assertEquals(Optional.of(Breach.DIED), Requests.breach(new Presence(true, false, true, 0), true, tol));
        assertEquals(Optional.of(Breach.WORLD), Requests.breach(new Presence(true, true, false, 0), true, tol));
    }

    @Test
    void hurtCancelsBeyondWarmupAndRefundsLateDebit() {
        Request<String> r = searching(alice, 50, false);
        AtomicInteger paid = new AtomicInteger();
        requests.charge(r, paid::incrementAndGet, () -> { });
        assertTrue(requests.hurt(alice).isPresent());
        ledger.debits.get(0).complete(true);
        requests.drain();
        assertEquals(0, paid.get());
        assertEquals(List.of(r.id()), ledger.refunds);
        assertEquals(FAIL_MS, requests.remainingMillis(alice));
    }

    @Test
    void hurtDuringWarmupCancels() {
        Request<String> r = begin(alice, 0);
        assertSame(r, requests.hurt(alice).orElseThrow());
        assertFalse(requests.live(r));
    }

    @Test
    void hurtNeverCancelsBypass() {
        Request<String> r = searching(alice, 0, true);
        assertTrue(requests.hurt(alice).isEmpty());
        assertTrue(requests.live(r));
        assertTrue(requests.hurt(bob).isEmpty());
    }
}
