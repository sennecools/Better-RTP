package com.betterrtp.search;

public record Bounds(int minX, int minZ, int maxX, int maxZ) {
    public static Bounds inside(double minX, double minZ, double maxX, double maxZ, int margin) {
        return new Bounds(
                clamp(Math.ceil(minX) + margin),
                clamp(Math.ceil(minZ) + margin),
                clamp(Math.floor(maxX) - 1 - margin),
                clamp(Math.floor(maxZ) - 1 - margin));
    }

    public boolean empty() {
        return minX > maxX || minZ > maxZ;
    }

    public boolean contains(int x, int z) {
        return x >= minX && x <= maxX && z >= minZ && z <= maxZ;
    }

    public long area() {
        return empty() ? 0 : ((long) maxX - minX + 1) * ((long) maxZ - minZ + 1);
    }

    public Bounds intersect(Bounds other) {
        return new Bounds(Math.max(minX, other.minX), Math.max(minZ, other.minZ),
                Math.min(maxX, other.maxX), Math.min(maxZ, other.maxZ));
    }

    private static int clamp(double value) {
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, value));
    }
}
