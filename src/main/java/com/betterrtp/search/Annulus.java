package com.betterrtp.search;

import java.util.Optional;
import java.util.random.RandomGenerator;

public record Annulus(int originX, int originZ, int min, int max, Bounds bounds) {
    public Annulus {
        if (min < 0 || max <= min) {
            throw new IllegalArgumentException("annulus needs 0 <= min < max, got " + min + ".." + max);
        }
    }

    public boolean contains(int x, int z) {
        long dx = (long) x - originX;
        long dz = (long) z - originZ;
        long distance = dx * dx + dz * dz;
        return distance >= (long) min * min && distance <= (long) max * max && bounds.contains(x, z);
    }

    public Bounds box() {
        return new Bounds(clamp((long) originX - max), clamp((long) originZ - max),
                clamp((long) originX + max), clamp((long) originZ + max)).intersect(bounds);
    }

    public boolean reachable() {
        return touches(box());
    }

    public boolean touches(Bounds area) {
        Bounds rect = area.intersect(bounds);
        if (rect.empty()) return false;
        long nearX = Math.clamp(originX, rect.minX(), rect.maxX()) - (long) originX;
        long nearZ = Math.clamp(originZ, rect.minZ(), rect.maxZ()) - (long) originZ;
        long farX = Math.max(Math.abs((long) rect.minX() - originX), Math.abs((long) rect.maxX() - originX));
        long farZ = Math.max(Math.abs((long) rect.minZ() - originZ), Math.abs((long) rect.maxZ() - originZ));
        return nearX * nearX + nearZ * nearZ <= (long) max * max && farX * farX + farZ * farZ >= (long) min * min;
    }

    public Optional<Candidate> sample(RandomGenerator random, int attempts) {
        if (!reachable()) return Optional.empty();
        Bounds box = box();
        double ring = Math.PI * ((double) max * max - (double) min * min);
        boolean fromBox = box.area() < ring;
        for (int i = 0; i < attempts; i++) {
            Candidate point = fromBox ? inBox(box, random) : inRing(random);
            if (contains(point.x(), point.z())) return Optional.of(point);
        }
        return Optional.empty();
    }

    private Candidate inBox(Bounds box, RandomGenerator random) {
        return new Candidate(random.nextInt(box.minX(), box.maxX() + 1), random.nextInt(box.minZ(), box.maxZ() + 1));
    }

    private Candidate inRing(RandomGenerator random) {
        double low = (double) min * min;
        double radius = Math.sqrt(low + random.nextDouble() * ((double) max * max - low));
        double angle = random.nextDouble() * Math.PI * 2;
        return new Candidate(clamp(Math.round(originX + Math.cos(angle) * radius)),
                clamp(Math.round(originZ + Math.sin(angle) * radius)));
    }

    private static int clamp(long value) {
        return Math.clamp(value, Integer.MIN_VALUE, Integer.MAX_VALUE);
    }
}
