package com.hideandseek.game;

/** Timed events during the seek phase, one every 5 minutes. */
public final class SeekStages {
    public static final long DEFAULT_MS = 5 * 60_000L;
    public static final int COUNT = 4;
    public static final int SPLIT = 1, THIRD_PERSON = 2, FIRST_PERSON = 3, NO_SNEAK = 4;
    /** How long a sneaking hider keeps glowing after they stop. */
    public static final long SNEAK_GLOW_MS = 4000;

    private SeekStages() { }

    public static String name(int stage) {
        return switch (stage) {
            case SPLIT -> "Area split";
            case THIRD_PERSON -> "3rd-person pic";
            case FIRST_PERSON -> "1st-person pic";
            case NO_SNEAK -> "Distances, no sneak";
            default -> "";
        };
    }

    /** Stage interval for a new seek phase; -Dhideandseek.stageSeconds shortens it for testing. */
    public static long intervalMs() {
        return Long.getLong("hideandseek.stageSeconds", DEFAULT_MS / 1000) * 1000L;
    }

    public static int stageAt(GameState st, long hostNow) {
        if (st.phase != Phase.SEEK || !st.settings.seekStages || st.stageMs <= 0) return 0;
        return (int) Math.max(0, Math.min(COUNT, (hostNow - st.phaseStart) / st.stageMs));
    }
}
