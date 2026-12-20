package com.betterrtp.mc;

import com.betterrtp.config.ConfigStore;
import com.betterrtp.config.Settings;
import com.betterrtp.core.Destination;
import com.betterrtp.core.Requests;
import com.betterrtp.core.Requests.Breach;
import com.betterrtp.core.Requests.Presence;
import com.betterrtp.core.Requests.Outcome;
import com.betterrtp.core.Requests.Request;
import com.betterrtp.core.Requests.Stage;
import com.betterrtp.integration.Links;
import com.betterrtp.search.Annulus;
import com.betterrtp.search.Bounds;
import com.betterrtp.search.Candidate;
import com.mojang.logging.LogUtils;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

public final class Controller {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int BYPASS_LEVEL = 2;
    private static final int ATTEMPTS = 3;
    private static final long TIMEOUT_TICKS = 20 * 60;
    private static final double MOVE_LIMIT_SQR = 0.5 * 0.5;
    private static final long FAILURE_COOLDOWN_MILLIS = 10_000;
    private static final int ACTION_BAR_INTERVAL = 10;
    private static final String CANCEL_COMMAND = "/betterrtp cancel";

    private final ConfigStore store;
    private final Links links;
    private final SearchService search;
    private final Requests<Job> requests;

    /** Per-request server state; touched only on the server thread. */
    private static final class Job {
        final ServerPlayer entity;
        final Settings settings;
        final ResourceKey<Level> dimension;
        final Vec3 origin;
        final AtomicInteger progress = new AtomicInteger();
        int warmupTicks;
        int warmupTotal;
        int attempts;
        BlockPos target;

        Job(ServerPlayer entity, Settings settings, int warmupTicks) {
            this.entity = entity;
            this.settings = settings;
            this.dimension = entity.serverLevel().dimension();
            this.origin = entity.position();
            this.warmupTicks = warmupTicks;
            this.warmupTotal = warmupTicks;
        }

        int originX() {
            return (int) Math.floor(origin.x);
        }

        int originZ() {
            return (int) Math.floor(origin.z);
        }
    }

    public Controller(ConfigStore store) {
        this.store = store;
        this.links = new Links();
        this.search = new SearchService();
        this.requests = new Requests<>(new Requests.Ledger() {
            @Override
            public CompletableFuture<Boolean> debit(UUID player, long coins, UUID request) {
                return links.debit(player, coins, request);
            }

            @Override
            public CompletableFuture<Boolean> refund(UUID player, long coins, UUID request) {
                return links.refund(player, coins, request).whenComplete((ok, error) -> {
                    if (error != null || !Boolean.TRUE.equals(ok)) {
                        LOGGER.error("Better-RTP could not refund {} coins to {} for request {}", coins, player, request, error);
                    }
                });
            }
        }, System::currentTimeMillis, FAILURE_COOLDOWN_MILLIS, (request, error) -> {
            LOGGER.error("Better-RTP teleport request {} crashed", request.id(), error);
            tell(request, "Teleport failed due to an internal error.", request.refundRequested());
        });
    }

    public Settings settings() {
        return store.get();
    }

    public Links links() {
        return links;
    }

    public void start(ServerPlayer p, Destination d) {
        start(p, d, () -> { }, () -> { });
    }

    /**
     * Preflights availability, admission and balance before any menu closes or warmup starts; runs exactly one of
     * the callbacks on the server thread and only begins the request after a passing preflight.
     */
    public void start(ServerPlayer p, Destination d, Runnable accepted, Runnable rejected) {
        UUID id = p.getUUID();
        Settings settings = settings();
        if (settings.blocked(d)) {
            refuse(p, d.name() + " is not available.", rejected);
            return;
        }
        boolean bypass = p.hasPermissions(BYPASS_LEVEL);
        if (!admitted(p, id, bypass, rejected)) {
            return;
        }
        long price = links.economy() ? settings.price(d) : 0;
        if (price == 0) {
            accepted.run();
            launch(p, d, settings, price, bypass);
            return;
        }
        String unverified = "Couldn't confirm you have " + links.format(price) + " for this teleport. Nothing was charged.";
        links.canAfford(id, price).whenComplete((ok, error) -> {
            if (error != null) {
                LOGGER.warn("Better-RTP balance preflight failed for {}", id, error);
            }
            p.server.execute(() -> {
                if (p.hasDisconnected() || p.isRemoved()) {
                    return;
                }
                if (!Boolean.TRUE.equals(ok)) {
                    refuse(p, unverified, rejected);
                } else if (admitted(p, id, bypass, rejected)) {
                    accepted.run();
                    launch(p, d, settings, price, bypass);
                }
            });
        });
    }

    private boolean admitted(ServerPlayer p, UUID id, boolean bypass, Runnable rejected) {
        return switch (requests.admit(id, bypass)) {
            case BUSY -> {
                refuse(p, "You already have a teleport in progress.", rejected);
                yield false;
            }
            case COOLDOWN -> {
                refuse(p, "You can teleport again in " + remaining(p) + "s.", rejected);
                yield false;
            }
            case OK -> true;
        };
    }

    private static void refuse(ServerPlayer p, String reason, Runnable rejected) {
        p.sendSystemMessage(Component.literal(reason).withStyle(ChatFormatting.RED));
        rejected.run();
    }

    private void launch(ServerPlayer p, Destination d, Settings settings, long price, boolean bypass) {
        int warmup = bypass ? 0 : settings.warmupSeconds() * 20;
        Request<Job> r = requests.begin(p.getUUID(), d, price, bypass, new Job(p, settings, warmup)).orElse(null);
        if (r == null) {
            return;
        }
        String cost = price > 0 ? " for " + links.format(price) : "";
        if (warmup > 0) {
            startingMessage(p, "Teleporting to " + d.name() + cost + " in " + settings.warmupSeconds() + "s. Don't move.");
        } else {
            startingMessage(p, "Searching for " + d.name() + cost + (bypass ? "..." : "... Stay still."));
            search(r);
        }
    }

    private static void startingMessage(ServerPlayer p, String text) {
        p.sendSystemMessage(Component.literal(text).withStyle(ChatFormatting.GOLD)
                .append(Component.literal(" [Cancel]").withStyle(Style.EMPTY.withColor(ChatFormatting.RED)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, CANCEL_COMMAND)))));
    }

    public void tick() {
        requests.drain();
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        for (Request<Job> r : requests.all()) {
            if (!eligible(server, r)) {
                continue;
            }
            if (r.stage() == Stage.WARMUP) {
                warmup(r);
            } else if (requests.age(r) > TIMEOUT_TICKS) {
                fail(r, "Teleport timed out.");
            } else {
                showProgress(r);
            }
        }
    }

    /** Cancels the player's request; false when nothing was in progress. */
    public boolean cancel(ServerPlayer p) {
        Optional<Request<Job>> live = requests.active(p.getUUID());
        boolean paid = live.map(Request::paid).orElse(false);
        return requests.cancel(p.getUUID()).map(r -> {
            tell(r, "Teleport cancelled.", paid);
            return true;
        }).orElse(false);
    }

    public void damage(ServerPlayer p) {
        Optional<Request<Job>> live = requests.active(p.getUUID());
        boolean paid = live.map(Request::paid).orElse(false);
        requests.hurt(p.getUUID()).ifPresent(r -> tell(r, "Teleport cancelled: you took damage.", paid));
    }

    public void close() {
        requests.close();
        search.close();
    }

    public int remaining(ServerPlayer p) {
        return (int) Math.ceil(requests.remainingMillis(p.getUUID()) / 1000.0);
    }

    /** Cancels {@code r} unless the same living player entity is still in place; false when it was cancelled. */
    private boolean eligible(MinecraftServer server, Request<Job> r) {
        Job job = r.context();
        ServerPlayer p = job.entity;
        boolean same = server.getPlayerList().getPlayer(r.player()) == p && !p.hasDisconnected() && !p.isRemoved();
        Presence presence = new Presence(same, p.isAlive(), p.serverLevel().dimension() == job.dimension,
                p.position().distanceToSqr(job.origin));
        Optional<Breach> breach = Requests.breach(presence, r.bypass(), MOVE_LIMIT_SQR);
        if (breach.isEmpty()) {
            return true;
        }
        boolean paid = r.paid();
        if (requests.finish(r, Outcome.CANCELLED)) {
            switch (breach.get()) {
                case GONE -> {
                }
                case DIED -> tell(r, "Teleport cancelled: you died.", paid);
                case WORLD -> tell(r, "Teleport cancelled: you changed dimension.", paid);
                case MOVED -> tell(r, "Teleport cancelled: you moved.", paid);
            }
        }
        return false;
    }

    private void warmup(Request<Job> r) {
        Job job = r.context();
        ServerPlayer p = job.entity;
        if (job.warmupTicks <= 0) {
            search(r);
            return;
        }
        if (job.warmupTicks % 20 == 0) {
            p.displayClientMessage(Component.literal("Teleporting in " + job.warmupTicks / 20 + "s - stand still")
                    .withStyle(ChatFormatting.GOLD), true);
        }
        swirl(p, job.warmupTotal - job.warmupTicks);
        job.warmupTicks--;
    }

    private static void swirl(ServerPlayer p, int elapsed) {
        ServerLevel level = p.serverLevel();
        double height = (elapsed % 40) / 20.0;
        for (int arm = 0; arm < 2; arm++) {
            double angle = elapsed * 0.35 + arm * Math.PI;
            level.sendParticles(ParticleTypes.PORTAL, p.getX() + Math.cos(angle) * 0.8, p.getY() + height,
                    p.getZ() + Math.sin(angle) * 0.8, 1, 0, 0, 0, 0);
        }
    }

    private void showProgress(Request<Job> r) {
        long age = requests.age(r);
        if (age != 1 && age % ACTION_BAR_INTERVAL != 0) {
            return;
        }
        Job job = r.context();
        String phase = switch (r.stage()) {
            case SEARCHING -> "Searching for " + r.destination().name() + " " + job.progress.get() + "%"
                    + (job.attempts > 1 ? " (attempt " + job.attempts + "/" + ATTEMPTS + ")" : "");
            case LANDING -> "Checking landing spot for " + r.destination().name();
            case CHARGING -> "Charging for " + r.destination().name();
            case TELEPORTING -> "Teleporting to " + r.destination().name();
            default -> null;
        };
        if (phase == null) {
            return;
        }
        job.entity.displayClientMessage(Component.literal(phase + " - " + CANCEL_COMMAND + " to cancel")
                .withStyle(ChatFormatting.GOLD), true);
    }

    private void search(Request<Job> r) {
        Job job = r.context();
        ServerLevel level = level(r);
        if (level == null || !requests.stage(r, Stage.SEARCHING)) {
            fail(r, "That dimension is no longer available.");
            return;
        }
        job.attempts++;
        job.progress.set(0);
        requests.await(r, search.find(level, job.originX(), job.originZ(), r.destination(), job.settings, r::closed,
                        value -> job.progress.accumulateAndGet(value, Math::max)),
                found -> found.ifPresentOrElse(c -> land(r, c), () -> fail(r, "No " + r.destination().name()
                        + " found nearby.")),
                error -> crash(r, "search", error));
    }

    private void land(Request<Job> r, Candidate c) {
        ServerLevel level = level(r);
        if (level == null) {
            fail(r, "That dimension is no longer available.");
            return;
        }
        if (!permitted(r, level, c.x(), c.z())) {
            retry(r);
            return;
        }
        requests.stage(r, Stage.LANDING);
        Destination d = r.destination();
        String biome = d.kind() == Destination.Kind.BIOME ? d.id() : null;
        requests.await(r, Landing.find(level, c.x(), c.z(), d.ocean(), biome),
                feet -> landed(r, feet),
                error -> crash(r, "landing", error));
    }

    private void landed(Request<Job> r, Optional<BlockPos> feet) {
        ServerLevel level = level(r);
        if (level == null) {
            fail(r, "That dimension is no longer available.");
            return;
        }
        if (feet.isEmpty() || !permitted(r, level, feet.get().getX(), feet.get().getZ()) || !biomeMatches(level, r, feet.get())) {
            retry(r);
            return;
        }
        r.context().target = feet.get();
        requests.charge(r, () -> teleport(r), () -> fail(r, "The payment of " + links.format(r.price())
                + " could not be completed. Nothing was charged."));
    }

    private void teleport(Request<Job> r) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            requests.finish(r, Outcome.CANCELLED);
            return;
        }
        if (!eligible(server, r)) {
            return;
        }
        Job job = r.context();
        ServerPlayer p = job.entity;
        ServerLevel level = level(r);
        BlockPos feet = job.target;
        boolean ocean = r.destination().ocean();
        if (level == null || !permitted(r, level, feet.getX(), feet.getZ()) || !Landing.safe(level, feet, ocean)) {
            fail(r, "The landing spot is no longer safe.");
            return;
        }
        requests.stage(r, Stage.TELEPORTING);
        settle(p);
        p.teleportTo(level, feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, p.getYRot(), p.getXRot());
        settle(p);
        requests.finish(r, Outcome.SUCCESS);
        if (!r.bypass()) {
            int seconds = job.settings.cooldown(r.destination(), links.level(r.player()));
            requests.cooldown(r.player(), seconds * 1000L);
        }
        String cost = r.price() > 0 ? " for " + links.format(r.price()) : "";
        p.sendSystemMessage(Component.literal("Teleported to " + r.destination().name() + cost + " at "
                + feet.getX() + ", " + feet.getY() + ", " + feet.getZ() + ".").withStyle(ChatFormatting.GREEN));
    }

    private static void settle(ServerPlayer p) {
        if (p.isSleeping()) {
            p.stopSleepInBed(true, true);
        }
        p.stopFallFlying();
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
        p.hurtMarked = true;
    }

    private void retry(Request<Job> r) {
        if (r.context().attempts < ATTEMPTS) {
            search(r);
        } else {
            fail(r, "Couldn't find a safe spot, try again.");
        }
    }

    private void fail(Request<Job> r, String reason) {
        boolean paid = r.paid();
        if (requests.finish(r, Outcome.FAILED)) {
            tell(r, reason, paid);
        }
    }

    private void crash(Request<Job> r, String step, Throwable error) {
        LOGGER.error("Better-RTP {} failed for request {}", step, r.id(), error);
        fail(r, "Teleport failed, please try again.");
    }

    private boolean permitted(Request<Job> r, ServerLevel level, int x, int z) {
        Job job = r.context();
        WorldBorder border = level.getWorldBorder();
        Bounds inside = Bounds.inside(border.getMinX(), border.getMinZ(), border.getMaxX(), border.getMaxZ(), 0);
        Annulus ring = new Annulus(job.originX(), job.originZ(), job.settings.minRadius(), job.settings.maxRadius(), inside);
        return ring.contains(x, z) && links.allowed(level, x, z);
    }

    private static boolean biomeMatches(ServerLevel level, Request<Job> r, BlockPos feet) {
        if (r.destination().kind() != Destination.Kind.BIOME) {
            return true;
        }
        ResourceLocation biome = ResourceLocation.tryParse(r.destination().id());
        return biome != null && level.getBiome(feet).is(biome);
    }

    private ServerLevel level(Request<Job> r) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? null : server.getLevel(r.context().dimension);
    }

    /** {@code paid} is the charge state before the request closed, so a refund can be mentioned. */
    private void tell(Request<Job> r, String reason, boolean paid) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        ServerPlayer p = server == null ? null : server.getPlayerList().getPlayer(r.player());
        if (p == null) {
            return;
        }
        String refund = paid && r.price() > 0 ? " Your " + links.format(r.price()) + " is being refunded." : "";
        p.sendSystemMessage(Component.literal(reason + refund).withStyle(ChatFormatting.RED));
    }
}
