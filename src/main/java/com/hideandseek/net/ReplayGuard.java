package com.hideandseek.net;

import com.hideandseek.HideAndSeekClient;

import java.nio.ByteBuffer;
import java.util.*;

/**
 * Drops messages that someone recorded and sent again. Three checks:
 * <ul>
 *   <li>every signature is accepted once (kept for {@link #SEEN_MS}). Ed25519 signatures are deterministic, so this
 *       also catches a room member who decrypts someone's message and re-encrypts it with a new IV,</li>
 *   <li>a sender's message may not be more than {@link #WINDOW_MS} older than the newest one we got from them
 *       (anything inside that window is still in the seen list),</li>
 *   <li>and no message may be more than {@link #MAX_SKEW_MS} away from our own clock, which stops replays
 *       of players who have gone quiet. That bound is loose because players' clocks are not synced.</li>
 * </ul>
 */
final class ReplayGuard {
    static final long SEEN_MS = 90_000;
    static final long WINDOW_MS = 60_000;
    static final long MAX_SKEW_MS = 10 * 60_000;

    private final Map<ByteBuffer, Long> seen = new HashMap<>();
    private final Map<UUID, Long> newest = new HashMap<>();
    private final Set<UUID> warnedSkew = new HashSet<>();
    private long lastPurge;

    /** @param signed signature (first 64 bytes) followed by the message. @return false if this signature was already seen. */
    synchronized boolean firstTime(byte[] signed, long now) {
        if (signed == null || signed.length < 64) return false;
        if (now - lastPurge > 5000) {
            lastPurge = now;
            seen.values().removeIf(at -> now - at > SEEN_MS);
        }
        return seen.putIfAbsent(ByteBuffer.wrap(Arrays.copyOf(signed, 64)), now) == null;
    }

    /** @return false if the sender's timestamp is too old (or absurdly far off). */
    synchronized boolean timely(UUID from, String name, long ts, long now) {
        if (Math.abs(now - ts) > MAX_SKEW_MS) {
            if (warnedSkew.add(from)) {
                HideAndSeekClient.LOG.warn("Ignoring messages from {}: their clock is {} min off from ours. Both PCs should set the time automatically.",
                        name, (ts - now) / 60_000);
            }
            return false;
        }
        Long top = newest.get(from);
        if (top != null && ts < top - WINDOW_MS) return false;
        if (top == null || ts > top) newest.put(from, ts);
        return true;
    }
}
