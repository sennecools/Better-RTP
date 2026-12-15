package com.betterrtp.mc;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Predicate;

import javax.annotation.Nullable;

import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkResult;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;

public final class Landing {
    private static final TicketType<ChunkPos> LOAD = TicketType.create("betterrtp_load", Comparator.comparingLong(ChunkPos::toLong));
    // Keeps the found chunk loaded long enough for the caller's recheck and teleport.
    private static final TicketType<ChunkPos> HOLD = TicketType.create("betterrtp_hold", Comparator.comparingLong(ChunkPos::toLong), 100);
    private static final int[][] COLUMN_OFFSETS = new int[256][];

    static {
        for (int i = 0; i < 256; i++) {
            COLUMN_OFFSETS[i] = new int[] {i & 15, i >> 4};
        }
    }

    private Landing() {
    }

    public static CompletableFuture<Optional<BlockPos>> find(ServerLevel level, int x, int z, boolean ocean, @Nullable String biomeId) {
        MinecraftServer server = level.getServer();
        if (!server.isSameThread()) {
            throw new IllegalStateException("Landing.find must be called on the server thread");
        }
        ResourceLocation biome = biomeId == null ? null : ResourceLocation.tryParse(biomeId);
        if (biomeId != null && (biome == null || !level.registryAccess().registryOrThrow(Registries.BIOME).containsKey(biome))) {
            throw new IllegalArgumentException("Unknown biome: " + biomeId);
        }
        ServerChunkCache chunks = level.getChunkSource();
        ChunkPos pos = new ChunkPos(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
        chunks.addRegionTicket(LOAD, pos, 0, pos);
        // Off the server thread getChunkFuture schedules the load instead of blocking the tick loop.
        return CompletableFuture
            .supplyAsync(() -> chunks.getChunkFuture(pos.x, pos.z, ChunkStatus.FULL, true), Util.backgroundExecutor())
            .thenCompose(future -> future)
            .handleAsync((ChunkResult<ChunkAccess> result, Throwable error) -> {
                chunks.removeRegionTicket(LOAD, pos, 0, pos);
                if (error != null) {
                    throw error instanceof CompletionException completion ? completion : new CompletionException(error);
                }
                if (!(result.orElse(null) instanceof LevelChunk chunk)) {
                    return Optional.<BlockPos>empty();
                }
                Optional<BlockPos> feet = search(level, chunk, x, z, ocean, biome);
                if (feet.isPresent()) {
                    chunks.addRegionTicket(HOLD, pos, 0, pos);
                }
                return feet;
            }, server);
    }

    public static boolean safe(ServerLevel level, BlockPos feet, boolean ocean) {
        BlockPos floor = feet.below();
        BlockPos head = feet.above();
        DimensionType dimension = level.dimensionType();
        int minY = level.getMinBuildHeight();
        if (floor.getY() < minY || head.getY() >= level.getMaxBuildHeight()) {
            return false;
        }
        if (dimension.hasCeiling() && head.getY() >= minY + dimension.logicalHeight()) {
            return false;
        }
        if (!level.getWorldBorder().isWithinBounds(feet)) {
            return false;
        }
        BlockState floorState = loadedState(level, floor);
        BlockState feetState = loadedState(level, feet);
        BlockState headState = loadedState(level, head);
        if (floorState == null || feetState == null || headState == null) {
            return false;
        }
        if (!passable(level, feet, feetState) || !passable(level, head, headState)) {
            return false;
        }
        if (!standable(level, floor, floorState, feetState, ocean, dimension.hasCeiling())) {
            return false;
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockState besideFeet = loadedState(level, feet.relative(direction));
            BlockState besideHead = loadedState(level, head.relative(direction));
            if (besideFeet == null || besideHead == null || hazardous(besideFeet) || hazardous(besideHead)) {
                return false;
            }
        }
        return true;
    }

    private static Optional<BlockPos> search(ServerLevel level, LevelChunk chunk, int x, int z, boolean ocean, @Nullable ResourceLocation biome) {
        int baseX = chunk.getPos().getMinBlockX();
        int baseZ = chunk.getPos().getMinBlockZ();
        int localX = x - baseX;
        int localZ = z - baseZ;
        Predicate<BlockPos> inBiome = biomeFilter(level, chunk, biome);
        int[][] order = Arrays.stream(COLUMN_OFFSETS)
            .filter(c -> biome == null || (interior(c[0]) && interior(c[1])))
            .sorted(Comparator.comparingInt(c -> square(c[0] - localX) + square(c[1] - localZ)))
            .toArray(int[][]::new);
        for (int[] column : order) {
            BlockPos feet = column(level, chunk, baseX + column[0], baseZ + column[1], ocean, inBiome);
            if (feet != null) {
                return Optional.of(feet);
            }
        }
        if (biome == null || level.dimensionType().hasCeiling()) {
            return Optional.empty();
        }
        // Cave-only biomes: full-depth scan of a 4x4 grid of interior columns bounds main-thread work.
        for (int[] column : order) {
            if (!undergroundSample(column[0]) || !undergroundSample(column[1])) {
                continue;
            }
            int columnX = baseX + column[0];
            int columnZ = baseZ + column[1];
            BlockPos feet = scanDown(level, columnX, columnZ, surfaceFeetY(chunk, columnX, columnZ) - 1, ocean, inBiome);
            if (feet != null) {
                return Optional.of(feet);
            }
        }
        return Optional.empty();
    }

    private static Predicate<BlockPos> biomeFilter(ServerLevel level, LevelChunk chunk, @Nullable ResourceLocation biome) {
        if (biome == null) {
            return feet -> true;
        }
        // Same blending as level.getBiome, fed only by this chunk; interior columns never sample neighbour cells.
        BiomeManager blended = level.getBiomeManager().withDifferentSource(chunk::getNoiseBiome);
        return feet -> blended.getBiome(feet).is(biome);
    }

    private static boolean interior(int local) {
        return local >= 2 && local <= 13;
    }

    private static boolean undergroundSample(int local) {
        return local >= 2 && local <= 11 && (local - 2) % 3 == 0;
    }

    @Nullable
    private static BlockPos column(ServerLevel level, LevelChunk chunk, int x, int z, boolean ocean, Predicate<BlockPos> inBiome) {
        DimensionType dimension = level.dimensionType();
        if (!dimension.hasCeiling()) {
            BlockPos feet = new BlockPos(x, surfaceFeetY(chunk, x, z), z);
            return safe(level, feet, ocean) && inBiome.test(feet) ? feet : null;
        }
        int top = Math.min(level.getMinBuildHeight() + dimension.logicalHeight(), level.getMaxBuildHeight()) - 2;
        return scanDown(level, x, z, top, ocean, inBiome);
    }

    @Nullable
    private static BlockPos scanDown(ServerLevel level, int x, int z, int top, boolean ocean, Predicate<BlockPos> inBiome) {
        for (int y = top; y > level.getMinBuildHeight(); y--) {
            BlockPos feet = new BlockPos(x, y, z);
            if (safe(level, feet, ocean) && inBiome.test(feet)) {
                return feet;
            }
        }
        return null;
    }

    private static int surfaceFeetY(LevelChunk chunk, int x, int z) {
        return chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) + 1;
    }

    private static boolean passable(ServerLevel level, BlockPos pos, BlockState state) {
        return state.getFluidState().isEmpty()
            && state.getCollisionShape(level, pos).isEmpty()
            && !hazardous(state)
            && !state.is(Blocks.COBWEB);
    }

    private static boolean standable(ServerLevel level, BlockPos floor, BlockState floorState, BlockState feetState, boolean ocean, boolean ceiling) {
        if (hazardous(floorState) || (ceiling && floorState.is(Blocks.BEDROCK))) {
            return false;
        }
        if (floorState.isFaceSturdy(level, floor, Direction.UP)) {
            return true;
        }
        FluidState fluid = floorState.getFluidState();
        return ocean && fluid.is(FluidTags.WATER) && fluid.isSource() && feetState.isAir();
    }

    private static boolean hazardous(BlockState state) {
        return state.getFluidState().is(FluidTags.LAVA)
            || state.is(BlockTags.FIRE)
            || state.is(BlockTags.CAMPFIRES)
            || state.is(Blocks.CACTUS)
            || state.is(Blocks.MAGMA_BLOCK)
            || state.is(Blocks.SWEET_BERRY_BUSH)
            || state.is(Blocks.WITHER_ROSE)
            || state.is(Blocks.POINTED_DRIPSTONE)
            || state.is(Blocks.POWDER_SNOW)
            || state.is(Blocks.NETHER_PORTAL)
            || state.is(Blocks.END_PORTAL)
            || state.is(Blocks.END_GATEWAY);
    }

    @Nullable
    private static BlockState loadedState(ServerLevel level, BlockPos pos) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()));
        return chunk == null ? null : chunk.getBlockState(pos);
    }

    private static int square(int value) {
        return value * value;
    }
}
