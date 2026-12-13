package com.hideandseek.net;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ReplayGuardTest {
    private static byte[] sig(int seed) {
        byte[] b = new byte[80];
        for (int i = 0; i < 64; i++) b[i] = (byte) (seed * 31 + i);
        return b;
    }

    @Test
    void sameSignatureOnlyOnce() {
        ReplayGuard g = new ReplayGuard();
        long now = 1_000_000;
        assertTrue(g.firstTime(sig(1), now));
        assertFalse(g.firstTime(sig(1), now + 10), "an exact copy, even re-encrypted, has the same signature");
        assertTrue(g.firstTime(sig(2), now));
    }

    @Test
    void seenSignaturesAreForgottenAfterAWhile() {
        ReplayGuard g = new ReplayGuard();
        long now = 1_000_000;
        assertTrue(g.firstTime(sig(1), now));
        assertTrue(g.firstTime(sig(9), now + ReplayGuard.SEEN_MS + 6000)); // triggers the purge
        assertTrue(g.firstTime(sig(1), now + ReplayGuard.SEEN_MS + 6000));
    }

    @Test
    void oldMessagesFromAnActiveSenderAreDropped() {
        ReplayGuard g = new ReplayGuard();
        UUID a = UUID.randomUUID();
        long now = 5_000_000;
        assertTrue(g.timely(a, "A", now, now));
        assertTrue(g.timely(a, "A", now - 2000, now), "a little out of order is fine");
        assertFalse(g.timely(a, "A", now - ReplayGuard.WINDOW_MS - 1, now));
        assertTrue(g.timely(UUID.randomUUID(), "B", now - ReplayGuard.WINDOW_MS - 1, now), "per sender");
    }

    @Test
    void wildlyWrongTimestampsAreDropped() {
        ReplayGuard g = new ReplayGuard();
        long now = 5_000_000_000L;
        assertFalse(g.timely(UUID.randomUUID(), "A", now - ReplayGuard.MAX_SKEW_MS - 1, now));
        assertFalse(g.timely(UUID.randomUUID(), "A", now + ReplayGuard.MAX_SKEW_MS + 1, now));
    }
}
