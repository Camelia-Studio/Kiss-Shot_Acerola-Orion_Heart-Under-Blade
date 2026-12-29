package org.camelia.studio.kiss.shot.acerola.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConcurrencyLimiterTest {
    @Test
    void limitsApplyPerServerAndOverall() {
        ConcurrencyLimiter limiter = new ConcurrencyLimiter(3, 2);

        assertTrue(limiter.tryAcquire("a"));
        assertTrue(limiter.tryAcquire("a"));
        assertFalse(limiter.tryAcquire("a"));
        assertTrue(limiter.tryAcquire("b"));
        assertFalse(limiter.tryAcquire("c"));

        limiter.release("a");
        assertTrue(limiter.tryAcquire("c"));
    }
}
