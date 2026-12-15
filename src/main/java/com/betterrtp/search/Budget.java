package com.betterrtp.search;

import java.time.Duration;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

public record Budget(long deadlineNanos, LongSupplier clock, BooleanSupplier cancelled) {
    public static Budget of(Duration limit, BooleanSupplier cancelled) {
        return of(limit, cancelled, System::nanoTime);
    }

    public static Budget of(Duration limit, BooleanSupplier cancelled, LongSupplier clock) {
        return new Budget(clock.getAsLong() + limit.toNanos(), clock, cancelled);
    }

    public boolean expired() {
        return clock.getAsLong() - deadlineNanos >= 0;
    }

    public boolean exhausted() {
        return expired() || cancelled.getAsBoolean();
    }
}
