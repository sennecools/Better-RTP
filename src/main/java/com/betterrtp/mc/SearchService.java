package com.betterrtp.mc;

import com.betterrtp.config.Settings;
import com.betterrtp.core.Destination;
import com.betterrtp.search.Annulus;
import com.betterrtp.search.Bounds;
import com.betterrtp.search.Budget;
import com.betterrtp.search.Candidate;
import com.betterrtp.search.CandidateCache;
import com.mojang.logging.LogUtils;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.random.RandomGenerator;
import java.util.stream.Collectors;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.border.WorldBorder;
import net.neoforged.neoforge.common.Tags;
import org.slf4j.Logger;

public final class SearchService {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String UNDERGROUND = Tags.Biomes.IS_UNDERGROUND.location().toString();
    private static final int BORDER_MARGIN = 16;
    private static final int SAMPLE_ATTEMPTS = 32;
    private static final int BIOME_POOL = 4;
    private static final int STRUCTURE_SITES = 24;
    private static final int STRUCTURE_VERIFICATIONS = 6;
    private static final Duration BIOME_DEADLINE = Duration.ofSeconds(10);
    private static final Duration STRUCTURE_DEADLINE = Duration.ofSeconds(30);
    private static final Duration CACHE_TTL = Duration.ofMinutes(2);
    private static final int CACHE_KEYS = 256;

    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(32), threads(), new ThreadPoolExecutor.AbortPolicy());
    private final CandidateCache<Candidate> biomes = new CandidateCache<>(CACHE_TTL, CACHE_KEYS, System::nanoTime);
    private final CandidateCache<StructureProbe.Site> structures =
            new CandidateCache<>(CACHE_TTL, CACHE_KEYS, System::nanoTime);
    private final Set<CompletableFuture<Optional<Candidate>>> pending = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;

    public SearchService() {
        executor.allowCoreThreadTimeOut(true);
    }

    public CompletableFuture<Optional<Candidate>> find(ServerLevel world, int originX, int originZ, Destination d,
                                                       Settings settings, BooleanSupplier cancelled,
                                                       IntConsumer progress) {
        MinecraftServer server = world.getServer();
        if (!server.isSameThread()) throw new IllegalStateException("SearchService.find must run on the server thread");
        CompletableFuture<Optional<Candidate>> result = new CompletableFuture<>();
        if (closed) {
            report(progress, 100);
            result.complete(Optional.empty());
            return result;
        }
        pending.add(result);
        result.whenComplete((found, error) -> pending.remove(result));
        WorldBorder border = world.getWorldBorder();
        Bounds bounds = Bounds.inside(border.getMinX(), border.getMinZ(), border.getMaxX(), border.getMaxZ(), BORDER_MARGIN);
        if (bounds.empty()) {
            report(progress, 100);
            result.complete(Optional.empty());
            return result;
        }
        Annulus annulus = new Annulus(originX, originZ, settings.minRadius(), settings.maxRadius(), bounds);
        Budget budget = Budget.of(d.kind() == Destination.Kind.STRUCTURE ? STRUCTURE_DEADLINE : BIOME_DEADLINE,
                () -> closed || cancelled.getAsBoolean());
        CandidateCache.Key key = new CandidateCache.Key(world.dimension().location().toString(),
                d.kind() + "|" + d.id() + "|" + annulus);
        try {
            switch (d.kind()) {
                case RANDOM -> randomSpot(world, annulus, d, settings, budget, progress, result);
                case BIOME -> biomeSpot(world, annulus, d, settings, budget, key, progress, result);
                case STRUCTURE -> structureSpot(world, annulus, d, budget, key, progress, result);
            }
        } catch (RuntimeException e) {
            result.completeExceptionally(e);
        }
        return result;
    }

    public void close() {
        closed = true;
        executor.shutdownNow();
        biomes.clear();
        structures.clear();
        for (CompletableFuture<Optional<Candidate>> future : List.copyOf(pending)) {
            future.complete(Optional.empty());
        }
    }

    private void randomSpot(ServerLevel world, Annulus annulus, Destination d, Settings settings, Budget budget,
                            IntConsumer progress, CompletableFuture<Optional<Candidate>> result) {
        BiomeProbe probe = new BiomeProbe(world);
        report(progress, 5);
        offThread(world, result, () -> {
            RandomGenerator random = new SplittableRandom();
            for (int i = 0; i < settings.samples() && !budget.exhausted(); i++) {
                report(progress, 5 + (int) (90L * i / settings.samples()));
                Optional<Candidate> point = annulus.sample(random, SAMPLE_ATTEMPTS);
                if (point.isEmpty()) return Optional.empty();
                Optional<Holder<Biome>> ground = probe.ground(point.get().x(), point.get().z());
                if (ground.isPresent() && (d.ocean() || !ground.get().is(BiomeTags.IS_OCEAN))) {
                    report(progress, 100);
                    return point;
                }
            }
            report(progress, 100);
            return Optional.empty();
        });
    }

    private void biomeSpot(ServerLevel world, Annulus annulus, Destination d, Settings settings, Budget budget,
                           CandidateCache.Key key, IntConsumer progress,
                           CompletableFuture<Optional<Candidate>> result) {
        Optional<Candidate> cached = biomes.poll(key);
        if (cached.isPresent()) {
            report(progress, 100);
            result.complete(cached);
            return;
        }
        ResourceLocation id = ResourceLocation.tryParse(d.id());
        Set<Holder<Biome>> targets = world.getChunkSource().getGenerator().getBiomeSource().possibleBiomes().stream()
                .filter(biome -> id != null && biome.is(id))
                .collect(Collectors.toUnmodifiableSet());
        if (targets.isEmpty()) {
            report(progress, 100);
            result.complete(Optional.empty());
            return;
        }
        BiomeProbe probe = new BiomeProbe(world);
        boolean underground = d.tags().contains(UNDERGROUND);
        report(progress, 5);
        offThread(world, result, () -> {
            RandomGenerator random = new SplittableRandom();
            List<Candidate> hits = new ArrayList<>();
            for (int i = 0; i < settings.samples() && hits.size() < BIOME_POOL && !budget.exhausted(); i++) {
                report(progress, 5 + (int) (90L * i / settings.samples()));
                Optional<Candidate> point = annulus.sample(random, SAMPLE_ATTEMPTS);
                if (point.isEmpty()) break;
                int x = point.get().x();
                int z = point.get().z();
                if (underground ? probe.column(x, z, targets::contains) : targets.contains(probe.surface(x, z))) {
                    hits.add(point.get());
                }
            }
            report(progress, 100);
            if (hits.isEmpty()) return Optional.empty();
            if (hits.size() > 1) biomes.put(key, hits.subList(1, hits.size()));
            return Optional.of(hits.getFirst());
        });
    }

    private void structureSpot(ServerLevel world, Annulus annulus, Destination d, Budget budget,
                               CandidateCache.Key key, IntConsumer progress,
                               CompletableFuture<Optional<Candidate>> result) {
        report(progress, 5);
        Optional<StructureProbe> found = StructureProbe.of(world, d.id());
        if (found.isEmpty() || structures.exhausted(key)) {
            report(progress, 100);
            result.complete(Optional.empty());
            return;
        }
        StructureProbe probe = found.get();
        if (verifyNext(world, probe, annulus, key, budget, STRUCTURE_VERIFICATIONS, progress, result)) return;
        BiomeProbe biomesProbe = new BiomeProbe(world);
        CompletableFuture<Boolean> planned = new CompletableFuture<>();
        offThread(world, planned, () -> {
            report(progress, 10);
            List<StructureProbe.Site> sites =
                    probe.sites(annulus, biomesProbe, new SplittableRandom(), STRUCTURE_SITES, budget);
            if (sites.isEmpty()) {
                report(progress, 100);
                if (!budget.exhausted()) structures.put(key, List.of());
                return false;
            }
            structures.put(key, sites);
            report(progress, 50);
            return true;
        });
        planned.whenComplete((ready, error) -> {
            if (error != null) {
                result.completeExceptionally(error);
            } else if (!ready || !verifyNext(world, probe, annulus, key, budget, STRUCTURE_VERIFICATIONS, progress, result)) {
                report(progress, 100);
                result.complete(Optional.empty());
            }
        });
    }

    private boolean verifyNext(ServerLevel world, StructureProbe probe, Annulus annulus, CandidateCache.Key key,
                               Budget budget, int left, IntConsumer progress,
                               CompletableFuture<Optional<Candidate>> result) {
        if (left <= 0 || budget.exhausted()) return false;
        Optional<StructureProbe.Site> site = structures.poll(key);
        if (site.isEmpty()) return false;
        report(progress, 50 + (int) (45L * (STRUCTURE_VERIFICATIONS - left) / STRUCTURE_VERIFICATIONS));
        probe.verify(world, site.get(), annulus, executor).whenComplete((found, error) -> {
            if (error != null) {
                result.completeExceptionally(error);
            } else if (found.isPresent()) {
                report(progress, 100);
                result.complete(found);
            } else if (!verifyNext(world, probe, annulus, key, budget, left - 1, progress, result)) {
                report(progress, 100);
                result.complete(Optional.empty());
            }
        });
        return true;
    }

    private static void report(IntConsumer progress, int percent) {
        progress.accept(Math.max(0, Math.min(100, percent)));
    }

    private <T> void offThread(ServerLevel world, CompletableFuture<T> result, Callable<T> task) {
        MinecraftServer server = world.getServer();
        executor.execute(() -> {
            try {
                T value = task.call();
                server.execute(() -> result.complete(value));
            } catch (Throwable e) {
                LOGGER.error("Better-RTP search failed in {}", world.dimension().location(), e);
                server.execute(() -> result.completeExceptionally(e));
            }
        });
    }

    private static ThreadFactory threads() {
        AtomicInteger count = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, "BetterRTP-Search-" + count.incrementAndGet());
            thread.setDaemon(true);
            thread.setPriority(Thread.NORM_PRIORITY - 1);
            return thread;
        };
    }
}
