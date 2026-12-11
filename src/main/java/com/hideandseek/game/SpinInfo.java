package com.hideandseek.game;

import java.util.List;
import java.util.Random;

/** A wheel spin decided by the host. Every client animates it identically from these numbers. */
public final class SpinInfo {
    public String kind; // "seeker" or "zone"
    public List<String> labels;
    public int winner;
    public long startAt;   // host clock ms
    public int durationMs;
    public int spins;
    public float jitter;   // -0.35..0.35 of a slice
    /** Relative slice sizes (null = all equal). */
    public List<Float> weights;

    public static SpinInfo create(String kind, List<String> labels, List<Float> weights, int winner, long startAt, int durationMs, Random rnd) {
        SpinInfo s = create(kind, labels, winner, startAt, durationMs, rnd);
        s.weights = weights;
        return s;
    }

    public static SpinInfo create(String kind, List<String> labels, int winner, long startAt, int durationMs, Random rnd) {
        SpinInfo s = new SpinInfo();
        s.kind = kind;
        s.labels = labels;
        s.winner = winner;
        s.startAt = startAt;
        s.durationMs = durationMs;
        s.spins = 5 + rnd.nextInt(3);
        s.jitter = (rnd.nextFloat() - 0.5f) * 0.7f;
        return s;
    }

    private float weight(int i) {
        return weights == null || i >= weights.size() ? 1f : Math.max(0.0001f, weights.get(i));
    }

    /** Start angle (degrees, clockwise from top) of slice i before rotation. */
    public float sliceStart(int i) {
        float total = 0, before = 0;
        for (int k = 0; k < labels.size(); k++) {
            if (k < i) before += weight(k);
            total += weight(k);
        }
        return 360f * before / total;
    }

    public float sliceSweep(int i) {
        float total = 0;
        for (int k = 0; k < labels.size(); k++) total += weight(k);
        return 360f * weight(i) / total;
    }

    /** Index of the slice at a wheel angle (degrees). */
    public int sliceAt(float angle) {
        for (int i = labels.size() - 1; i >= 0; i--) if (angle >= sliceStart(i)) return i;
        return 0;
    }

    /** Final clockwise rotation (degrees) such that the top pointer lands on the winner slice. */
    public float totalRotation() {
        float target = sliceStart(winner) + sliceSweep(winner) * (0.5f + jitter);
        return spins * 360f + (360f - target);
    }

    public long endAt() {
        return startAt + durationMs;
    }
}
