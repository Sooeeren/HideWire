package com.hideandseek.game;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Timed events during the seek phase. The host picks which ones, in which order and how often
 * (Settings.events, randomEvents, eventSeconds); the order for the running round is GameState.events,
 * and GameState.seekStage says how many of them have happened.
 */
public final class SeekStages {
    public static final long DEFAULT_MS = 5 * 60_000L;
    /** Event ids. The first four are the classic ones; their effects last for the rest of the round. */
    public static final int SPLIT = 1, THIRD_PERSON = 2, FIRST_PERSON = 3, NO_SNEAK = 4,
            TAUNT_ALL = 5, CHECKPOINTS = 6, CAPTURE = 7, BOUNTY = 8, SEEKER_BEACON = 9, SONAR = 10;
    public static final int[] ALL = {SPLIT, THIRD_PERSON, FIRST_PERSON, NO_SNEAK, TAUNT_ALL, CHECKPOINTS, CAPTURE, BOUNTY, SEEKER_BEACON, SONAR};
    /** How long a sneaking hider keeps glowing after they stop. */
    public static final long SNEAK_GLOW_MS = 4000;

    private SeekStages() { }

    public static String name(int ev) {
        return switch (ev) {
            case SPLIT -> "Area split";
            case THIRD_PERSON -> "3rd-person pic";
            case FIRST_PERSON -> "1st-person pic";
            case NO_SNEAK -> "Distances, no sneak";
            case TAUNT_ALL -> "Everyone taunts";
            case CHECKPOINTS -> "Checkpoint task";
            case CAPTURE -> "Capture zone";
            case BOUNTY -> "Bounty";
            case SEEKER_BEACON -> "Seeker beacon";
            case SONAR -> "Sonar ping";
            default -> "?";
        };
    }

    /** A few words under the big title (titles can't wrap; the toast has the full text). */
    public static String tagline(int ev) {
        return switch (ev) {
            case SPLIT -> "Seekers see which half you're in";
            case THIRD_PERSON -> "Send a third-person screenshot";
            case FIRST_PERSON -> "Send a first-person screenshot";
            case NO_SNEAK -> "Sneakers glow";
            case TAUNT_ALL -> "Every hider taunts";
            case CHECKPOINTS -> "Hiders: visit the beacons";
            case CAPTURE -> "Hiders: stand in the circle";
            case BOUNTY -> "One hider is worth double";
            case SEEKER_BEACON -> "Seekers: reach the beacon";
            case SONAR -> "Every hider pings";
            default -> "";
        };
    }

    public static String describe(int ev) {
        return switch (ev) {
            case SPLIT -> "The area is cut in two; seekers see which half each hider is in.";
            case THIRD_PERSON -> "Hiders send a third-person screenshot.";
            case FIRST_PERSON -> "Hiders send a first-person screenshot.";
            case NO_SNEAK -> "Everyone sees rounded distances to everyone; sneaking hiders glow.";
            case TAUNT_ALL -> "Every hider plays a taunt at once.";
            case CHECKPOINTS -> "Hiders must visit checkpoints before a deadline, or get revealed. Reward: a powerup.";
            case CAPTURE -> "A circle appears; a hider who stands in it for 20 s gets points and a powerup.";
            case BOUNTY -> "One hider gets a bounty: finding them is worth double.";
            case SEEKER_BEACON -> "A beacon for seekers: reach it to get a sonar ping.";
            case SONAR -> "Every hider makes a short sound at their position.";
            default -> "";
        };
    }

    /** Event interval for a new seek phase; -Dhideandseek.stageSeconds shortens it for testing. */
    public static long intervalMs(Settings c) {
        Long dev = Long.getLong("hideandseek.stageSeconds");
        return (dev != null ? dev : Math.max(30, c.eventSeconds)) * 1000L;
    }

    /** The events of a new round: the host's list in order, or a random pick from it. */
    public static List<Integer> plan(Settings c, Random rnd) {
        List<Integer> out = new ArrayList<>();
        if (!c.seekStages) return out;
        for (int ev : c.events) if (!out.contains(ev) && name(ev).length() > 1) out.add(ev);
        if (c.randomEvents) {
            Collections.shuffle(out, rnd);
            while (out.size() > Math.max(1, c.eventCount)) out.remove(out.size() - 1);
        }
        return out;
    }

    /** How many events have happened by this time. */
    public static int stageAt(GameState st, long hostNow) {
        if (st.phase != Phase.SEEK || st.stageMs <= 0 || st.events.isEmpty()) return 0;
        return (int) Math.max(0, Math.min(st.events.size(), (hostNow - st.phaseStart) / st.stageMs));
    }

    /** Has this event happened in the running seek phase? (Its effect then lasts until the round ends.) */
    public static boolean active(GameState st, int ev) {
        if (st.phase != Phase.SEEK) return false;
        int i = st.events.indexOf(ev);
        return i >= 0 && i < st.seekStage;
    }

    /** The event at a 1-based stage number, 0 if none. */
    public static int eventAt(GameState st, int stage) {
        return stage >= 1 && stage <= st.events.size() ? st.events.get(stage - 1) : 0;
    }
}
