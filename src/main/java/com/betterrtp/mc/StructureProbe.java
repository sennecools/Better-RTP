package com.betterrtp.mc;

import com.betterrtp.search.Annulus;
import com.betterrtp.search.Budget;
import com.betterrtp.search.Candidate;
import com.betterrtp.search.RegionGrid;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicLong;
import java.util.random.RandomGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkLevel;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;

final class StructureProbe {
    record Site(int chunkX, int chunkZ) {}

    private static final int CELL_LIMIT = 256;
    private static final TicketType<Long> TICKET = TicketType.create("betterrtp_search", Long::compare, 20 * 60);
    // Negative region distance holds the chunk at exactly STRUCTURE_STARTS instead of loading it fully.
    private static final int TICKET_DISTANCE =
            ChunkLevel.byStatus(FullChunkStatus.FULL) - ChunkLevel.byStatus(ChunkStatus.STRUCTURE_STARTS);
    private static final AtomicLong TICKETS = new AtomicLong();

    private final Holder<Structure> structure;
    private final ChunkGeneratorStructureState state;
    private final List<StructurePlacement> placements;

    private StructureProbe(Holder<Structure> structure, ChunkGeneratorStructureState state,
                           List<StructurePlacement> placements) {
        this.structure = structure;
        this.state = state;
        this.placements = placements;
    }

    static Optional<StructureProbe> of(ServerLevel level, String id) {
        if (!level.structureManager().shouldGenerateStructures()) return Optional.empty();
        ResourceLocation location = ResourceLocation.tryParse(id);
        if (location == null) return Optional.empty();
        ChunkGeneratorStructureState state = level.getChunkSource().getGeneratorState();
        return level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolder(ResourceKey.create(Registries.STRUCTURE, location))
                .map(holder -> new StructureProbe(holder, state, state.getPlacementsForStructure(holder).stream()
                        .filter(p -> p instanceof RandomSpreadStructurePlacement
                                || p instanceof ConcentricRingsStructurePlacement)
                        .toList()))
                .filter(probe -> !probe.placements.isEmpty());
    }

    List<Site> sites(Annulus annulus, BiomeProbe biomes, RandomGenerator random, int limit, Budget budget) {
        List<StructurePlacement> order = new ArrayList<>(placements);
        Collections.shuffle(order, Random.from(random));
        List<Site> sites = new ArrayList<>();
        for (StructurePlacement placement : order) {
            for (ChunkPos chunk : chunks(placement, annulus, random)) {
                if (sites.size() >= limit || budget.exhausted()) return sites;
                if (fits(placement, chunk, annulus, biomes)) sites.add(new Site(chunk.x, chunk.z));
            }
        }
        return sites;
    }

    CompletableFuture<Optional<Candidate>> verify(ServerLevel level, Site site, Annulus annulus, Executor worker) {
        MinecraftServer server = level.getServer();
        ServerChunkCache chunks = level.getChunkSource();
        ChunkPos pos = new ChunkPos(site.chunkX(), site.chunkZ());
        long key = TICKETS.incrementAndGet();
        return CompletableFuture.runAsync(() -> chunks.addRegionTicket(TICKET, pos, TICKET_DISTANCE, key), server)
                .thenComposeAsync(ignored -> chunks.getChunkFuture(pos.x, pos.z, ChunkStatus.STRUCTURE_STARTS, true), worker)
                .thenApplyAsync(result -> located(result.orElse(null), annulus), server)
                .whenCompleteAsync((found, error) -> chunks.removeRegionTicket(TICKET, pos, TICKET_DISTANCE, key), server);
    }

    private List<ChunkPos> chunks(StructurePlacement placement, Annulus annulus, RandomGenerator random) {
        if (placement instanceof RandomSpreadStructurePlacement spread) {
            int spacing = spread.spacing();
            long seed = state.getLevelSeed();
            return RegionGrid.cells(annulus, spacing * 16, CELL_LIMIT, random).stream()
                    .map(cell -> spread.getPotentialStructureChunk(seed, cell.x() * spacing, cell.z() * spacing))
                    .toList();
        }
        List<ChunkPos> rings = state.getRingPositionsFor((ConcentricRingsStructurePlacement) placement);
        if (rings == null) return List.of();
        List<ChunkPos> shuffled = new ArrayList<>(rings);
        Collections.shuffle(shuffled, Random.from(random));
        return shuffled;
    }

    private boolean fits(StructurePlacement placement, ChunkPos chunk, Annulus annulus, BiomeProbe biomes) {
        int x = chunk.getMiddleBlockX();
        int z = chunk.getMiddleBlockZ();
        return annulus.contains(x, z)
                && placement.isStructureChunk(state, chunk.x, chunk.z)
                && biomes.column(x, z, structure.value().biomes()::contains);
    }

    private Optional<Candidate> located(ChunkAccess chunk, Annulus annulus) {
        if (chunk == null) return Optional.empty();
        StructureStart start = chunk.getStartForStructure(structure.value());
        if (start == null || !start.isValid()) return Optional.empty();
        BlockPos center = start.getBoundingBox().getCenter();
        return annulus.contains(center.getX(), center.getZ())
                ? Optional.of(new Candidate(center.getX(), center.getZ()))
                : Optional.empty();
    }
}
