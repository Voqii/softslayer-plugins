package com.voqii.slayercup.core;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

class CooldownsTest {
    @Test
    void blocksInsideWindowAndSaysWhen() {
        AtomicLong now = new AtomicLong(1_000_000);
        Cooldowns c = new Cooldowns(now::get);
        assertTrue(c.tryFire("p1:7", 30_000).allowed());
        now.addAndGet(10_000);
        Cooldowns.Result r = c.tryFire("p1:7", 30_000);
        assertFalse(r.allowed());
        assertEquals(1_030_000, r.retryAtMs());
        assertTrue(c.tryFire("p1:8", 30_000).allowed(), "keys are independent");
        now.set(1_030_000);
        assertTrue(c.tryFire("p1:7", 30_000).allowed());
    }

    @Test
    void zeroCooldownAlwaysAllowed() {
        Cooldowns c = new Cooldowns(() -> 5);
        assertTrue(c.tryFire("x", 0).allowed());
        assertTrue(c.tryFire("x", 0).allowed());
    }
}
