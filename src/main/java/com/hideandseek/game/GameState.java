package com.hideandseek.game;

import com.hideandseek.map.Zone;

import java.util.*;

/** The full shared game state. The host owns it and broadcasts it as a snapshot. */
public final class GameState {
    public UUID hostId;
    public String hostName;
    public int round;
    /** Increases every time a new host takes over the room. */
    public int epoch;
    public List<PlayerEntry> players = new ArrayList<>();
    public Phase phase = Phase.LOBBY;
    public long phaseStart;
    public long phaseEnd; // host clock ms, 0 = no timer
    public Settings settings = new Settings();
    public String packName;
    public List<Zone> zones = new ArrayList<>();
    public int zoneId = -1;
    public UUID seeker;
    public UUID pendingSeeker;
    public UUID lastSeeker;
    public SpinInfo spin;
    public Map<String, Integer> votes = new HashMap<>();
    public String result;
    /** Number of hiders when the round started (infection turns hiders into seekers). */
    public int hidersAtStart;
    /** Host clock ms of the next forced taunt during the seek phase, 0 = none. */
    public long nextForcedTaunt;
    /** Seek-phase events reached so far (0-4, see SeekStages) and how long each step takes, in ms. */
    public int seekStage;
    public long stageMs = SeekStages.DEFAULT_MS;

    public PlayerEntry player(UUID id) {
        if (id == null) return null;
        for (PlayerEntry p : players) if (id.equals(p.id)) return p;
        return null;
    }

    public PlayerEntry playerByName(String name) {
        if (name == null) return null;
        for (PlayerEntry p : players) if (name.equalsIgnoreCase(p.name)) return p;
        return null;
    }

    public Zone zone() {
        return zoneById(zoneId);
    }

    public Zone zoneById(int id) {
        for (Zone z : zones) if (z.id == id) return z;
        return null;
    }

    public int hidersTotal() {
        if (hidersAtStart > 0) return hidersAtStart;
        int n = 0;
        for (PlayerEntry p : players) if (p.role == Role.HIDER) n++;
        return n;
    }

    public int hidersLeft() {
        int n = 0;
        for (PlayerEntry p : players) if (p.role == Role.HIDER && !p.found) n++;
        return n;
    }

    public boolean isSeeker(UUID id) {
        PlayerEntry p = player(id);
        return p != null && p.role == Role.SEEKER;
    }

    public int seekerCount() {
        int n = 0;
        for (PlayerEntry p : players) if (p.role == Role.SEEKER) n++;
        return n;
    }

    /** Find a player by uuid, falling back to name (players added from the tab list). */
    public PlayerEntry playerFor(UUID id, String name) {
        PlayerEntry p = player(id);
        return p != null ? p : playerByName(name);
    }

    /** Seekers are known (and glow) from the end of the wheel spin until the round is over. */
    public boolean seekersKnown() {
        return phase == Phase.PICK_AREA || phase == Phase.GATHER || phase == Phase.HIDE
                || phase == Phase.SEEK || phase == Phase.REVEAL;
    }

    /** Players who take part in the next spin. */
    public java.util.List<PlayerEntry> participants() {
        java.util.List<PlayerEntry> out = new java.util.ArrayList<>();
        for (PlayerEntry p : players) {
            if (p.id.equals(hostId) && !settings.hostPlays) continue;
            out.add(p);
        }
        return out;
    }

    /** Lottery weight for becoming seeker next round (0 = can't be picked). */
    public int seekerWeight(PlayerEntry p, java.util.List<PlayerEntry> pool) {
        if (!pool.contains(p)) return 0;
        if (settings.excludeLastSeeker && pool.size() > 2 && p.id.equals(lastSeeker)) return 0;
        return settings.fairOdds ? Math.max(1, p.tickets) : 1;
    }

    /** Chance (0..1) that this player becomes seeker next round. */
    public double seekerChance(PlayerEntry p) {
        java.util.List<PlayerEntry> pool = participants();
        int total = 0;
        for (PlayerEntry q : pool) total += seekerWeight(q, pool);
        return total == 0 ? 0 : (double) seekerWeight(p, pool) / total;
    }

    public boolean infection() {
        return settings.mode == Settings.Mode.INFECTION;
    }

    public String nameOf(UUID id) {
        PlayerEntry p = player(id);
        return p == null ? "?" : p.name;
    }

    public int votesFor(int zone) {
        int n = 0;
        for (int v : votes.values()) if (v == zone) n++;
        return n;
    }
}
