package com.betterrtp.search;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class BudgetTest {
    @Test
    void expiresAtDeadline() {
        AtomicLong now = new AtomicLong(Long.MAX_VALUE - 5);
        Budget budget = Budget.of(Duration.ofNanos(10), () -> false, now::get);
        assertFalse(budget.exhausted());
        now.addAndGet(9);
        assertFalse(budget.exhausted());
        now.addAndGet(1);
        assertTrue(budget.expired());
        assertTrue(budget.exhausted());
    }

    @Test
    void cancellationExhausts() {
        AtomicBoolean cancelled = new AtomicBoolean();
        Budget budget = Budget.of(Duration.ofHours(1), cancelled::get);
        assertFalse(budget.exhausted());
        cancelled.set(true);
        assertTrue(budget.exhausted());
        assertFalse(budget.expired());
    }
}
