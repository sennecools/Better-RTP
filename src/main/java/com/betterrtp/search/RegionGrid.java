package com.betterrtp.search;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.random.RandomGenerator;

public final class RegionGrid {
    public record Cell(int x, int z) {}

    private RegionGrid() {}

    public static List<Cell> cells(Annulus annulus, int cellBlocks, int limit, RandomGenerator random) {
        if (cellBlocks <= 0) throw new IllegalArgumentException("cell size must be positive");
        if (limit <= 0 || !annulus.reachable()) return List.of();
        Bounds box = annulus.box();
        long minX = Math.floorDiv(box.minX(), cellBlocks);
        long maxX = Math.floorDiv(box.maxX(), cellBlocks);
        long minZ = Math.floorDiv(box.minZ(), cellBlocks);
        long maxZ = Math.floorDiv(box.maxZ(), cellBlocks);
        long total = (maxX - minX + 1) * (maxZ - minZ + 1);
        return total <= (long) limit * 4
                ? enumerate(annulus, cellBlocks, (int) minX, (int) maxX, (int) minZ, (int) maxZ, limit, random)
                : scatter(annulus, cellBlocks, limit, random);
    }

    public static boolean overlaps(Annulus annulus, int cellBlocks, Cell cell) {
        long x = (long) cell.x() * cellBlocks;
        long z = (long) cell.z() * cellBlocks;
        return annulus.touches(new Bounds(clamp(x), clamp(z), clamp(x + cellBlocks - 1), clamp(z + cellBlocks - 1)));
    }

    private static int clamp(long value) {
        return Math.clamp(value, Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

    private static List<Cell> enumerate(Annulus annulus, int cellBlocks, int minX, int maxX, int minZ, int maxZ,
                                        int limit, RandomGenerator random) {
        List<Cell> cells = new ArrayList<>();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                Cell cell = new Cell(x, z);
                if (overlaps(annulus, cellBlocks, cell)) cells.add(cell);
            }
        }
        Collections.shuffle(cells, Random.from(random));
        return cells.size() > limit ? List.copyOf(cells.subList(0, limit)) : List.copyOf(cells);
    }

    private static List<Cell> scatter(Annulus annulus, int cellBlocks, int limit, RandomGenerator random) {
        Set<Cell> cells = new LinkedHashSet<>();
        for (int i = 0; i < limit * 8 && cells.size() < limit; i++) {
            Optional<Candidate> point = annulus.sample(random, 16);
            if (point.isEmpty()) break;
            cells.add(new Cell(Math.floorDiv(point.get().x(), cellBlocks), Math.floorDiv(point.get().z(), cellBlocks)));
        }
        return List.copyOf(cells);
    }
}
