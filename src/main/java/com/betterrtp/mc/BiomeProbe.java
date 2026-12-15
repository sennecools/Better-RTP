package com.betterrtp.mc;

import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

// Built on the server thread; queries only run generator noise math, so worker threads may call them.
final class BiomeProbe {
    private static final int COLUMN_STEP = 8;

    private final ChunkGenerator generator;
    private final BiomeSource source;
    private final RandomState random;
    private final Climate.Sampler sampler;
    private final LevelHeightAccessor height;

    BiomeProbe(ServerLevel level) {
        this.generator = level.getChunkSource().getGenerator();
        this.source = generator.getBiomeSource();
        this.random = level.getChunkSource().randomState();
        this.sampler = random.sampler();
        this.height = LevelHeightAccessor.create(level.getMinBuildHeight(), level.getHeight());
    }

    Holder<Biome> surface(int x, int z) {
        return at(x, surfaceY(x, z), z);
    }

    Optional<Holder<Biome>> ground(int x, int z) {
        int y = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, height, random);
        if (y <= height.getMinBuildHeight()) return Optional.empty();
        return Optional.of(at(x, Math.min(y, height.getMaxBuildHeight() - 1), z));
    }

    boolean column(int x, int z, Predicate<Holder<Biome>> match) {
        for (int y = surfaceY(x, z); y >= height.getMinBuildHeight(); y -= COLUMN_STEP) {
            if (match.test(at(x, y, z))) return true;
        }
        return false;
    }

    private int surfaceY(int x, int z) {
        int y = generator.getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG, height, random);
        return Math.clamp(y, height.getMinBuildHeight(), height.getMaxBuildHeight() - 1);
    }

    private Holder<Biome> at(int x, int y, int z) {
        return source.getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), sampler);
    }
}
