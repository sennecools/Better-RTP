package com.betterrtp.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** One live teleport request per player; call everything from the server thread except ledger callbacks. */
public final class Requests<C> {

    public interface Ledger {
        CompletableFuture<Boolean> debit(UUID player, long coins, UUID request);

        CompletableFuture<Boolean> refund(UUID player, long coins, UUID request);
    }

    public enum Stage { WARMUP, CHECKING, SEARCHING, LANDING, CHARGING, TELEPORTING, DONE }

    public enum Admission { OK, BUSY, COOLDOWN }

    public enum Breach { GONE, DIED, WORLD, MOVED }

    /** Snapshot of the requesting player; {@code sameEntity} is false after logout or respawn. */
    public record Presence(boolean sameEntity, boolean alive, boolean sameWorld, double movedSqr) {
    }

    public enum Outcome { SUCCESS, CANCELLED, FAILED }

    private enum Charge { NONE, PENDING, PAID, KEPT, REFUNDED }

    public static final class Request<C> {
        private final UUID id = UUID.randomUUID();
        private final UUID player;
        private final Destination destination;
        private final long price;
        private final C context;
        private final boolean bypass;
        private final AtomicBoolean closed = new AtomicBoolean();
        private final AtomicReference<Charge> charge = new AtomicReference<>(Charge.NONE);
        private Stage stage = Stage.WARMUP;
        private long stagedAt;
        private boolean searched;

        private Request(UUID player, Destination destination, long price, boolean bypass, C context, long now) {
            this.player = player;
            this.destination = destination;
            this.price = price;
            this.bypass = bypass;
            this.context = context;
            this.stagedAt = now;
        }

        public UUID id() {
            return id;
        }

        public UUID player() {
            return player;
        }

        public Destination destination() {
            return destination;
        }

        public long price() {
            return price;
        }

        public C context() {
            return context;
        }

        public Stage stage() {
            return stage;
        }

        public boolean bypass() {
            return bypass;
        }

        /** Thread-safe; true once the request is finished, cancelled or failed. */
        public boolean closed() {
            return closed.get();
        }

        public boolean paid() {
            Charge c = charge.get();
            return c == Charge.PAID || c == Charge.KEPT;
        }

        public boolean refundRequested() {
            return price > 0 && charge.get() == Charge.REFUNDED;
        }
    }

    private final Ledger ledger;
    private final LongSupplier clock;
    private final long failureCooldownMillis;
    private final BiConsumer<Request<C>, RuntimeException> crashed;
    private final Map<UUID, Request<C>> active = new HashMap<>();
    private final Map<UUID, Long> cooldowns = new HashMap<>();
    private final Queue<Runnable> inbox = new ConcurrentLinkedQueue<>();
    private long ticks;

    public Requests(Ledger ledger, LongSupplier clock, long failureCooldownMillis,
                    BiConsumer<Request<C>, RuntimeException> crashed) {
        this.ledger = ledger;
        this.clock = clock;
        this.failureCooldownMillis = failureCooldownMillis;
        this.crashed = crashed;
    }

    public Admission admit(UUID player, boolean bypass) {
        if (active.containsKey(player)) {
            return Admission.BUSY;
        }
        return !bypass && remainingMillis(player) > 0 ? Admission.COOLDOWN : Admission.OK;
    }

    /** Starts a request in {@link Stage#WARMUP}, or returns empty unless {@link #admit} allows it. */
    public Optional<Request<C>> begin(UUID player, Destination destination, long price, boolean bypass, C context) {
        if (admit(player, bypass) != Admission.OK) {
            return Optional.empty();
        }
        Request<C> r = new Request<>(player, destination, Math.max(0, price), bypass, context, ticks);
        active.put(player, r);
        return Optional.of(r);
    }

    public Optional<Request<C>> active(UUID player) {
        return Optional.ofNullable(active.get(player));
    }

    public List<Request<C>> all() {
        return new ArrayList<>(active.values());
    }

    public boolean live(Request<C> r) {
        return active.get(r.player) == r && !r.closed.get();
    }

    public boolean stage(Request<C> r, Stage stage) {
        if (!live(r) || stage == Stage.DONE) {
            return false;
        }
        r.stage = stage;
        r.stagedAt = ticks;
        r.searched |= stage.compareTo(Stage.CHECKING) >= 0;
        return true;
    }

    /** The reason a request may no longer proceed; movement is ignored for bypassing players. */
    public static Optional<Breach> breach(Presence presence, boolean bypass, double toleranceSqr) {
        if (!presence.sameEntity()) {
            return Optional.of(Breach.GONE);
        }
        if (!presence.alive()) {
            return Optional.of(Breach.DIED);
        }
        if (!presence.sameWorld()) {
            return Optional.of(Breach.WORLD);
        }
        if (!bypass && presence.movedSqr() > toleranceSqr) {
            return Optional.of(Breach.MOVED);
        }
        return Optional.empty();
    }

    /** Cancels the player's live request at any stage unless it bypasses. */
    public Optional<Request<C>> hurt(UUID player) {
        Request<C> r = active.get(player);
        return r != null && !r.bypass && finish(r, Outcome.CANCELLED) ? Optional.of(r) : Optional.empty();
    }

    /** Ticks spent in the current stage, counted by {@link #drain()} calls. */
    public long age(Request<C> r) {
        return ticks - r.stagedAt;
    }

    /** Settles {@code future} on the owning thread; results for requests no longer live are dropped. */
    public <T> void await(Request<C> r, CompletionStage<T> future, Consumer<T> next, Consumer<Throwable> failed) {
        future.whenComplete((value, error) -> inbox.add(() -> {
            if (live(r)) {
                guard(r, () -> {
                    if (error != null) {
                        failed.accept(error);
                    } else {
                        next.accept(value);
                    }
                });
            }
        }));
    }

    /** Debits the request price once; a debit that lands after the request closed is refunded. */
    public void charge(Request<C> r, Runnable paid, Runnable declined) {
        if (!stage(r, Stage.CHARGING) || !r.charge.compareAndSet(Charge.NONE, Charge.PENDING)) {
            return;
        }
        if (r.price == 0) {
            r.charge.set(Charge.PAID);
            inbox.add(() -> {
                if (live(r)) {
                    guard(r, paid);
                }
            });
            return;
        }
        CompletableFuture<Boolean> debit;
        try {
            debit = ledger.debit(r.player, r.price, r.id);
        } catch (RuntimeException e) {
            debit = CompletableFuture.failedFuture(e);
        }
        debit.whenComplete((ok, error) -> {
            if (error == null && Boolean.TRUE.equals(ok)) {
                r.charge.set(Charge.PAID);
                if (r.closed.get()) {
                    refund(r);
                    return;
                }
                inbox.add(() -> {
                    if (live(r)) {
                        guard(r, paid);
                    }
                });
            } else {
                r.charge.compareAndSet(Charge.PENDING, Charge.NONE);
                inbox.add(() -> {
                    if (live(r)) {
                        guard(r, declined);
                    }
                });
            }
        });
    }

    /** Closes a live request; anything but success refunds a completed debit. */
    public boolean finish(Request<C> r, Outcome outcome) {
        if (!live(r)) {
            return false;
        }
        active.remove(r.player);
        r.stage = Stage.DONE;
        if (outcome == Outcome.SUCCESS) {
            r.charge.compareAndSet(Charge.PAID, Charge.KEPT);
        }
        r.closed.set(true);
        refund(r);
        if (outcome != Outcome.SUCCESS && r.searched && !r.bypass) {
            long until = clock.getAsLong() + failureCooldownMillis;
            cooldowns.merge(r.player, until, Math::max);
        }
        return true;
    }

    public Optional<Request<C>> cancel(UUID player) {
        Request<C> r = active.get(player);
        return r != null && finish(r, Outcome.CANCELLED) ? Optional.of(r) : Optional.empty();
    }

    /** Advances the tick clock and runs settled callbacks on the owning thread. */
    public void drain() {
        ticks++;
        for (int n = inbox.size(); n > 0; n--) {
            Runnable task = inbox.poll();
            if (task == null) {
                return;
            }
            task.run();
        }
    }

    private void guard(Request<C> r, Runnable step) {
        try {
            step.run();
        } catch (RuntimeException e) {
            finish(r, Outcome.FAILED);
            crashed.accept(r, e);
        }
    }

    public void close() {
        for (Request<C> r : all()) {
            finish(r, Outcome.CANCELLED);
        }
        inbox.clear();
    }

    public void cooldown(UUID player, long durationMillis) {
        cooldowns.put(player, clock.getAsLong() + durationMillis);
    }

    public long remainingMillis(UUID player) {
        long nowMillis = clock.getAsLong();
        Long until = cooldowns.get(player);
        if (until == null) {
            return 0;
        }
        if (until <= nowMillis) {
            cooldowns.remove(player);
            return 0;
        }
        return until - nowMillis;
    }

    private void refund(Request<C> r) {
        if (r.charge.compareAndSet(Charge.PAID, Charge.REFUNDED) && r.price > 0) {
            ledger.refund(r.player, r.price, r.id);
        }
    }
}
