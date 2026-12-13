package com.hideandseek.game;

import java.util.UUID;

public final class PlayerEntry {
    public UUID id;
    public String name;
    public boolean hasMod;
    public Role role = Role.HIDER;
    public boolean found;
    public boolean outside;
    /** From seek stage 1: which half of the area this hider is in (0 = unknown). */
    public int half;
    /** From seek stage 4: last known x, y, z (sent by the host so far-away players get a distance too). */
    public double[] pos;
    /** Seeker lottery tickets: +1 per round not picked, back to 1 when picked. */
    public int tickets = 1;
    /** Lobby ready check. */
    public boolean ready;
    /** Points this round, and for the whole session (kept across rounds). */
    public int points;
    public int score;
    /** Session statistics, for the highlights and the summary at the end. */
    public Stats stats = new Stats();
    /** Seeker: tag balls held (-1 = unlimited) and host time the next used one comes back (0 = none). */
    public int balls = -1;
    public long ballNext;
    /** Active effects (powerups): name -> host time it ends. */
    public java.util.Map<String, Long> fx = new java.util.HashMap<>();
    /** Powerups held, used with V. */
    public java.util.List<String> items = new java.util.ArrayList<>();
    /** Coins picked up this round. */
    public int coins;
    /** Checkpoint task: done this time; capture zone: seconds held so far. */
    public boolean taskDone;
    public int capture;
    /** Teams mode: 1 = red, 2 = blue (0 = none). */
    public int team;
    /** Prop hunt: what this hider looks like (block or entity id, null = themselves). */
    public String disguise;

    public boolean has(String effect, long hostNow) {
        Long until = fx.get(effect);
        return until != null && until > hostNow;
    }

    /** Session statistics. */
    public static final class Stats {
        public int rounds, roundsSurvived, finds, taunts, throwsMade, hits, coins, tasks;
        public long survivedMs;
        public int longestHit;
    }
    /** Public key the player signs with (set by the host on JOIN). Public, so a new host after a handover knows it too. */
    public String pk;
    /** Public X25519 key: messages meant only for this player are sealed with it. */
    public String dk;
    /** Mod version the player joined with (null = unknown). */
    public String ver;

    public PlayerEntry() { }

    public PlayerEntry(UUID id, String name, boolean hasMod) {
        this.id = id;
        this.name = name;
        this.hasMod = hasMod;
    }
}
