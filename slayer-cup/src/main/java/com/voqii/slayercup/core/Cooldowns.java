package com.voqii.slayercup.core;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/** Per-key cooldowns with an injected millisecond clock. Not thread-safe (main thread). */
public final class Cooldowns {
    private final LongSupplier nowMs;
    private final Map<String, Long> lastFired = new HashMap<>();

    public Cooldowns(LongSupplier nowMs) {
        this.nowMs = nowMs;
    }

    /** {@code allowed} or, when blocked, the epoch ms at which the key frees up ({@code retryAtMs}). */
    public record Result(boolean allowed, long retryAtMs) {
    }

    /** Fires (and records) when allowed; a blocked call records nothing. */
    public Result tryFire(String key, long cooldownMs) {
        long now = nowMs.getAsLong();
        Long last = lastFired.get(key);
        if (cooldownMs <= 0 || last == null || now - last >= cooldownMs) {
            lastFired.put(key, now);
            return new Result(true, now);
        }
        return new Result(false, last + cooldownMs);
    }

    public void clear(String keyPrefix) {
        lastFired.keySet().removeIf(k -> k.startsWith(keyPrefix));
    }
}
