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
    /** This round's seek events, in order (see SeekStages). */
    public List<Integer> events = new ArrayList<>();
    /** Bounty event: finding this hider is worth double. */
    public UUID bounty;
    /** Checkpoint task: x/z of each checkpoint, how many a hider must reach, and the deadline (host clock, 0 = none). */
    public List<double[]> beacons = new ArrayList<>();
    public int taskNeed;
    public long taskUntil;
    /** Capture zone: x, z, radius (null = none) and when it closes. */
    public double[] capture;
    public long captureUntil;
    /** Coins still lying around: x, z. */
    public List<double[]> coinSpots = new ArrayList<>();
    /** Seeker beacon: x, z (null = none). */
    public double[] seekerBeacon;
    /** Post-round highlights (longest survivor, closest call, longest tag-ball hit). */
    public List<String> highlights = new ArrayList<>();
    /** Everyone the wheel picked as seeker this round (infected hiders are not in here). */
    public List<UUID> seekerIds = new ArrayList<>();

    /** Shrinking zone: the circle's center (x, z), or null when it isn't shrinking right now. */
    public double[] shrinkCenter() {
        Zone z = zone();
        if (!settings.shrink || phase != Phase.SEEK || z == null || z.points.size() < 3) return null;
        return z.center();
    }

    /** Shrinking zone radius at this host time: from the farthest corner down to shrinkTo percent, over the seek phase. */
    public double shrinkRadius(long hostNow) {
        double[] c = shrinkCenter();
        if (c == null) return Double.MAX_VALUE;
        double r0 = 0;
        for (int[] p : zone().points) r0 = Math.max(r0, Math.hypot(p[0] - c[0], p[1] - c[1]));
        double r1 = r0 * Math.max(10, Math.min(100, settings.shrinkTo)) / 100.0;
        double t = phaseEnd > phaseStart ? Math.max(0, Math.min(1, (hostNow - phaseStart) / (double) (phaseEnd - phaseStart))) : 0;
        return r0 + (r1 - r0) * t;
    }

    /** Inside the playable area right now (the area, and the shrinking circle if that's on)? */
    public boolean inPlay(double x, double y, double z, long hostNow) {
        Zone zn = zone();
        if (zn == null || !zn.contains(x, y, z)) return false;
        double[] c = shrinkCenter();
        return c == null || Math.hypot(x - c[0], z - c[1]) <= shrinkRadius(hostNow);
    }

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

    /** May this player tag that one right now? (Depends on the game mode.) */
    public boolean canTag(PlayerEntry finder, PlayerEntry target) {
        if (finder == null || target == null || finder == target || phase != Phase.SEEK) return false;
        if (settings.mode == Settings.Mode.TEAMS) {
            return finder.team > 0 && target.team > 0 && finder.team != target.team && !finder.found && !target.found;
        }
        return finder.role == Role.SEEKER && target.role == Role.HIDER && !target.found;
    }

    /** Does this player hunt others right now (tag ball, tag key, seeker HUD)? */
    public boolean hunts(PlayerEntry p) {
        if (p == null || p.role == Role.SPECTATOR) return false;
        if (settings.mode == Settings.Mode.TEAMS) return p.team > 0 && !p.found;
        return p.role == Role.SEEKER;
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

    /** "Alex" or "Alex and Sam": the seekers the wheel picked. */
    public String seekerNames() {
        List<String> n = new ArrayList<>();
        for (UUID id : seekerIds) n.add(nameOf(id));
        if (n.isEmpty() && seeker != null) n.add(nameOf(seeker));
        if (n.size() <= 1) return n.isEmpty() ? "?" : n.get(0);
        return Tr.t("hideandseek.msg.names_and", String.join(", ", n.subList(0, n.size() - 1)), n.get(n.size() - 1));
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
