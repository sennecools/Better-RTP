package com.betterrtp.search;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Optional;
import java.util.function.LongSupplier;

public final class CandidateCache<T> {
    public record Key(String world, String query) {}

    private record Entry<T>(Deque<T> pool, long expiresNanos) {}

    private final long ttlNanos;
    private final int maxKeys;
    private final LongSupplier clock;
    private final LinkedHashMap<Key, Entry<T>> entries = new LinkedHashMap<>(16, 0.75f, true);

    public CandidateCache(Duration ttl, int maxKeys, LongSupplier clock) {
        if (ttl.isNegative() || ttl.isZero() || maxKeys <= 0) {
            throw new IllegalArgumentException("cache needs a positive ttl and size");
        }
        this.ttlNanos = ttl.toNanos();
        this.maxKeys = maxKeys;
        this.clock = clock;
    }

    public synchronized void put(Key key, Collection<T> pool) {
        purge();
        entries.put(key, new Entry<>(new ArrayDeque<>(pool), clock.getAsLong() + ttlNanos));
        Iterator<Key> eldest = entries.keySet().iterator();
        while (entries.size() > maxKeys) {
            eldest.next();
            eldest.remove();
        }
    }

    public synchronized boolean exhausted(Key key) {
        Entry<T> entry = live(key);
        return entry != null && entry.pool().isEmpty();
    }

    public synchronized Optional<T> poll(Key key) {
        Entry<T> entry = live(key);
        if (entry == null || entry.pool().isEmpty()) return Optional.empty();
        T next = entry.pool().poll();
        if (entry.pool().isEmpty()) entries.remove(key);
        return Optional.of(next);
    }

    public synchronized void invalidate(String world) {
        entries.keySet().removeIf(key -> key.world().equals(world));
    }

    public synchronized void clear() {
        entries.clear();
    }

    public synchronized int size() {
        purge();
        return entries.size();
    }

    private Entry<T> live(Key key) {
        Entry<T> entry = entries.get(key);
        if (entry != null && clock.getAsLong() - entry.expiresNanos() >= 0) {
            entries.remove(key);
            return null;
        }
        return entry;
    }

    private void purge() {
        long now = clock.getAsLong();
        entries.values().removeIf(entry -> now - entry.expiresNanos() >= 0);
    }
}
