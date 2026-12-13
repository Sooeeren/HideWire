package com.hideandseek.game;

import com.hideandseek.map.MapPack;
import com.hideandseek.map.MapShare;
import com.hideandseek.map.Zone;
import com.hideandseek.net.Envelope;
import com.hideandseek.net.Msg;
import com.hideandseek.net.Session;
import com.hideandseek.ui.Hud;

import java.security.SecureRandom;
import java.util.*;

/** Authoritative game logic. Only exists on the host's PC. */
public final class HostLogic {
    private final HostLink s;
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("hideandseek");
    private final Random rnd = new SecureRandom();
    private final Map<UUID, Long> lastTaunt = new HashMap<>();
    /** Per player and taunt: when it was last played (each taunt has its own cooldown). */
    private final Map<UUID, long[]> tauntUsed = new HashMap<>();
    /** Seek phase: when each hider was found (host clock). */
    private final Map<UUID, Long> foundAt = new HashMap<>();
    private final Map<UUID, double[]> lastPos = new HashMap<>();
    /** When each position arrived, and the velocity (blocks per ms) between the last two, to predict where players are now. */
    private final Map<UUID, Long> posAt = new HashMap<>();
    private final Map<UUID, double[]> vel = new HashMap<>();
    private final Map<UUID, Long> inZoneAt = new HashMap<>(); // last time a player reported being inside the area
    private final Map<UUID, Long> lastFlyToast = new HashMap<>();
    private final Map<UUID, Long> lastThrow = new HashMap<>();
    private final Map<UUID, Long> lastCamToast = new HashMap<>();
    private final Map<UUID, Long> lastChat = new HashMap<>();
    /** Last time each player's client sent us anything; silent too long = lost connection. */
    private final Map<UUID, Long> lastSeen = new HashMap<>();
    /** Where each hider was when the seek phase began. Host-only: never in the snapshot, or the seeker would see it. */
    private final Map<UUID, double[]> spots = new HashMap<>();
    /** Hiders already reported for leaving their spot (re-armed once they come back). */
    private final Set<UUID> strayed = new HashSet<>();
    private long lastSeenScan;
    /** Where every player was during the round, about once a second: footprints and the reveal map. */
    private final Map<UUID, List<double[]>> trails = new HashMap<>();
    /** Decoys standing in the world: id -> owner. */
    private final Map<String, UUID> decoys = new HashMap<>();
    private int decoyCounter;
    private long lastPowerupGift;
    /** Clients ping at least every 15 s (and send their position every second in a round). */
    private static final long LOST_MS = 45000;
    private long lastForced;
    private long lastSnapshot;
    private long lastTileIndex;
    private boolean dirty = true;
    private final MapShare.Sender tileSender = new MapShare.Sender();

    private HostLogic(HostLink s, boolean adopted) {
        this.s = s;
    }

    /**
     * Host handover: continue an existing room from the last snapshot.
     * The old host is removed; if it was the seeker mid-round, the round is stopped.
     */
    public static HostLogic adopt(HostLink s, UUID oldHost) {
        HostLogic h = new HostLogic(s, true);
        GameState st = s.state();
        String oldName = st.nameOf(oldHost);
        st.epoch++;
        st.hostId = s.selfId();
        st.hostName = s.selfName();
        PlayerEntry old = st.player(oldHost);
        if (old != null) st.players.remove(old);
        PlayerEntry me = st.player(s.selfId());
        if (me != null) {
            me.hasMod = true;
            me.pk = s.publicKey();
            me.dk = s.dhPublicKey();
            me.ver = s.modVersion();
        }
        h.lastForced = now();
        boolean midRound = st.phase != Phase.LOBBY && st.phase != Phase.REVEAL;
        boolean noSeekerLeft = st.phase == Phase.SPIN ? oldHost != null && oldHost.equals(st.pendingSeeker) : st.seekerCount() == 0;
        if (st.settings.mode == Settings.Mode.TEAMS) noSeekerLeft = false; // nobody is "the seeker" in teams
        if (midRound && noSeekerLeft) {
            h.toLobby();
            st.result = Tr.t("hideandseek.msg.the_seeker_left_round_stopped", oldName);
        } else if (st.phase == Phase.SEEK && h.roundOver()) {
            h.endRound(true);
        }
        // Snapshot first so everyone accepts us as the new host, then tell them.
        h.dirty = false;
        h.lastSnapshot = now();
        s.broadcast(Msg.SNAPSHOT, st, null);
        h.toast(Tr.t("hideandseek.msg.is_now_the_host_left", s.selfName(), oldName), 0xFF81C784);
        h.system(Tr.t("hideandseek.msg.left_the_room_is_now", oldName, s.selfName()));
        h.lastTileIndex = now() - 110000; // re-announce the map soon
        return h;
    }

    public HostLogic(HostLink s) {
        this.s = s;
        GameState st = s.state();
        st.hostId = s.selfId();
        st.hostName = s.selfName();
        PlayerEntry me = new PlayerEntry(s.selfId(), s.selfName(), true);
        me.pk = s.publicKey();
        me.dk = s.dhPublicKey();
        me.ver = s.modVersion();
        st.players.add(me);
        if (!(s instanceof Session)) return; // tests: no wheel picture, no map pack
        WheelArt.restore(st.settings);
        MapPack p = com.hideandseek.map.PackManager.getActive();
        if (p != null) setPack(p);
    }

    private GameState st() {
        return s.state();
    }

    private static long now() {
        return System.currentTimeMillis();
    }

    public void markDirty() {
        dirty = true;
    }

    // ------------------------------------------------------------------ tick

    public void tick() {
        GameState st = st();
        long now = now();
        if (st.phaseEnd > 0 && now >= st.phaseEnd) onPhaseTimeout();
        if (st.phase == Phase.SEEK && st.settings.forcedTauntEvery > 0
                && now - lastForced >= st.settings.forcedTauntEvery * 1000L) {
            lastForced = now;
            forcedTaunts();
        }
        long nextForced = st.phase == Phase.SEEK && st.settings.forcedTauntEvery > 0
                ? lastForced + st.settings.forcedTauntEvery * 1000L : 0;
        if (nextForced != st.nextForcedTaunt) {
            st.nextForcedTaunt = nextForced;
            dirty = true;
        }
        seekStages(st, now);
        rechargeBalls(st, now);
        if (now - lastSeenScan > 5000) {
            lastSeenScan = now;
            checkLostPlayers(now);
        }
        // Travel phase ends early once everyone with the mod is inside the area.
        if (st.phase == Phase.GATHER && now - st.phaseStart > 3000 && everyoneInArea(now)) {
            toast(Tr.t("hideandseek.msg.everyone_is_in_the_area"), 0xFF81C784);
            startHiding();
        }
        if (dirty || now - lastSnapshot > 5000) {
            dirty = false;
            lastSnapshot = now;
            s.broadcast(Msg.SNAPSHOT, st, null);
        }
        if (now - lastTileIndex > 120000) sendTileIndex(null);
        if (s instanceof Session ss) tileSender.tick(ss, st.packName);
    }

    private long lastStageScan;

    /** Seek-phase events: announce each new stage, keep hider halves and (stage 4) positions up to date. */
    private void seekStages(GameState st, long now) {
        int stage = SeekStages.stageAt(st, now);
        if (stage != st.seekStage) {
            int old = st.seekStage;
            st.seekStage = stage;
            dirty = true;
            for (int k = old + 1; k <= stage; k++) startEvent(SeekStages.eventAt(st, k));
        }
        if (now - lastStageScan < 1000) return;
        lastStageScan = now;
        powerupTick(st, now);
        taskTick(st, now);
        trackClosest(st);
        Zone z = st.zone();
        boolean split = SeekStages.active(st, SeekStages.SPLIT);
        if (SeekStages.active(st, SeekStages.NO_SNEAK)) sendDistances(st);
        for (PlayerEntry p : st.players) {
            double[] pos = lastPos.get(p.id);
            int half = split && z != null && pos != null && z.points.size() >= 3
                    && p.role == Role.HIDER && !p.found ? z.halfOf(pos[0], pos[2]) : 0;
            if (half != p.half) {
                p.half = half;
                dirty = true;
            }
            // Only seekers' positions go in the snapshot (host setting); stage 4 distances go to each player on their own.
            // Whole blocks are plenty, and keep the snapshot from changing on every small step.
            double[] share = null;
            if (pos != null && st.settings.seekersOnMap && p.role == Role.SEEKER
                    && (st.phase == Phase.HIDE || st.phase == Phase.SEEK)) {
                share = new double[]{Math.round(pos[0]), Math.round(pos[1]), Math.round(pos[2])};
            }
            if (!java.util.Arrays.equals(share, p.pos)) {
                p.pos = share;
                dirty = true;
            }
        }
    }

    /** A seek event just happened: announce it and do what it does right away. */
    private void startEvent(int ev) {
        GameState st = st();
        switch (ev) {
            case SeekStages.SPLIT -> toast(Tr.t("hideandseek.msg.the_area_is_split_in"), 0xFFFFD54F);
            case SeekStages.THIRD_PERSON -> toast(Tr.t("hideandseek.msg.hiders_send_a_third_person"), 0xFFFFD54F);
            case SeekStages.FIRST_PERSON -> toast(Tr.t("hideandseek.msg.hiders_send_a_first_person"), 0xFFFFD54F);
            case SeekStages.NO_SNEAK -> toast(Tr.t("hideandseek.msg.distances_to_everyone_are_shown"), 0xFFFFD54F);
            case SeekStages.TAUNT_ALL -> {
                toast(Tr.t("hideandseek.msg.everyone_taunts"), 0xFFCE93D8);
                forcedTaunts();
            }
            case SeekStages.SONAR -> {
                toast(Tr.t("hideandseek.msg.sonar_every_hider_pings"), 0xFF81D4FA);
                sonar();
            }
            default -> onTaskEvent(ev);
        }
    }

    // ------------------------------------------------------------------ tasks

    /** Checkpoints each hider has reached (indexes into st.beacons). Host-only. */
    private final Map<UUID, Set<Integer>> visited = new HashMap<>();
    /** Wiring puzzle: when each player last said it's open, and when they last finished one. */
    private final Map<UUID, Long> puzzleOpen = new HashMap<>(), puzzleStart = new HashMap<>(), puzzleDone = new HashMap<>();

    private void onTaskEvent(int ev) {
        GameState st = st();
        Zone z = st.zone();
        if (z == null) return;
        long now = now();
        switch (ev) {
            case SeekStages.CHECKPOINTS -> {
                st.beacons = new ArrayList<>();
                for (int i = 0; i < Math.max(1, st.settings.checkpoints); i++) st.beacons.add(com.hideandseek.map.Geometry.randomInside(z.points, rnd, 4));
                st.taskNeed = (st.beacons.size() + 1) / 2;
                st.taskUntil = now + st.settings.checkpointSeconds * 1000L;
                visited.clear();
                for (PlayerEntry p : st.players) p.taskDone = false;
                toast(Tr.t("hideandseek.msg.checkpoints_hiders_reach_of_within", st.taskNeed, st.beacons.size(), st.settings.checkpointSeconds), 0xFFFFD54F);
            }
            case SeekStages.CAPTURE -> {
                double[] c = com.hideandseek.map.Geometry.randomInside(z.points, rnd, 6);
                st.capture = new double[]{c[0], c[1], 4};
                st.captureUntil = now + 120_000;
                for (PlayerEntry p : st.players) p.capture = 0;
                toast(Tr.t("hideandseek.msg.a_capture_zone_appeared_hiders"), 0xFFFFD54F);
            }
            case SeekStages.BOUNTY -> {
                List<PlayerEntry> left = new ArrayList<>();
                for (PlayerEntry p : st.players) if (p.role == Role.HIDER && !p.found) left.add(p);
                if (left.isEmpty()) return;
                PlayerEntry b = left.get(rnd.nextInt(left.size()));
                st.bounty = b.id;
                toast(Tr.t("hideandseek.msg.bounty_on_finding_them_is", b.name), 0xFFFFD54F);
            }
            case SeekStages.SEEKER_BEACON -> {
                st.seekerBeacon = com.hideandseek.map.Geometry.randomInside(z.points, rnd, 4);
                toast(Tr.t("hideandseek.msg.a_seeker_beacon_appeared_the"), 0xFFFFD54F);
            }
            default -> { }
        }
        dirty = true;
    }

    /** A new position report: checkpoints, coins, the seeker beacon. */
    private void taskPosition(PlayerEntry p, double[] pos) {
        GameState st = st();
        if (st.phase != Phase.SEEK || p == null) return;
        long now = now();
        boolean hiding = p.role == Role.HIDER && !p.found;
        if (hiding && st.taskUntil > now && !p.taskDone) {
            Set<Integer> v = visited.computeIfAbsent(p.id, k -> new HashSet<>());
            for (int i = 0; i < st.beacons.size(); i++) {
                double[] b = st.beacons.get(i);
                if (Math.hypot(b[0] - pos[0], b[1] - pos[2]) <= 3 && v.add(i)) {
                    s.sendPrivate(Msg.VISITED, Map.of("ids", new ArrayList<>(v)), p.id);
                    if (v.size() >= st.taskNeed) {
                        p.taskDone = true;
                        p.stats.tasks++;
                        dirty = true;
                        award(p, 5, Tr.t("hideandseek.msg.checkpoints_done"));
                        giveItem(p);
                    }
                }
            }
        }
        if (hiding && !st.coinSpots.isEmpty()) {
            for (java.util.Iterator<double[]> it = st.coinSpots.iterator(); it.hasNext(); ) {
                double[] c = it.next();
                if (Math.hypot(c[0] - pos[0], c[1] - pos[2]) > 1.6) continue;
                it.remove();
                p.coins++;
                p.stats.coins++;
                dirty = true;
                award(p, 2, Tr.t("hideandseek.msg.coin"));
            }
        }
        if (p.role == Role.SEEKER && st.seekerBeacon != null && Math.hypot(st.seekerBeacon[0] - pos[0], st.seekerBeacon[1] - pos[2]) <= 3) {
            st.seekerBeacon = null;
            dirty = true;
            toast(Tr.t("hideandseek.msg.reached_the_seeker_beacon_sonar", p.name), 0xFF81D4FA);
            sonar();
        }
    }

    /** Once a second: checkpoint deadline, capture progress, the puzzle noise. */
    private void taskTick(GameState st, long now) {
        if (st.phase != Phase.SEEK) return;
        if (st.taskUntil > 0 && now >= st.taskUntil) {
            st.taskUntil = 0;
            for (PlayerEntry p : st.players) {
                if (p.role != Role.HIDER || p.found || p.taskDone) continue;
                double[] at = lastPos.get(p.id);
                toast(Tr.t("hideandseek.msg.missed_the_checkpoints_and_was", p.name), 0xFFFF7043);
                if (at != null) {
                    for (PlayerEntry q : st.players) {
                        if (q.role == Role.SEEKER) s.sendPrivate(Msg.REVEAL_POS, Map.of("name", p.name, "x", at[0], "y", at[1], "z", at[2]), q.id);
                    }
                }
            }
            st.beacons = new ArrayList<>();
            dirty = true;
        }
        if (st.capture != null) {
            if (now >= st.captureUntil) {
                st.capture = null;
                toast(Tr.t("hideandseek.msg.the_capture_zone_closed"), 0xFFAAAAAA);
                dirty = true;
            } else {
                for (PlayerEntry p : st.players) {
                    double[] at = lastPos.get(p.id);
                    boolean in = p.role == Role.HIDER && !p.found && at != null
                            && Math.hypot(st.capture[0] - at[0], st.capture[1] - at[2]) <= st.capture[2];
                    int was = p.capture;
                    p.capture = in ? p.capture + 1 : Math.max(0, p.capture - 1);
                    if (p.capture != was) dirty = true;
                    if (p.capture >= 20) {
                        p.stats.tasks++;
                        award(p, 8, Tr.t("hideandseek.msg.captured_the_zone"));
                        giveItem(p);
                        toast(Tr.t("hideandseek.msg.captured_the_zone2", p.name), 0xFFFFD54F);
                        st.capture = null;
                        for (PlayerEntry q : st.players) q.capture = 0;
                        break;
                    }
                }
            }
        }
        // a hider doing the wiring puzzle makes noise
        for (Map.Entry<UUID, Long> en : puzzleOpen.entrySet()) {
            if (now - en.getValue() > 3000) continue;
            double[] at = lastPos.get(en.getKey());
            PlayerEntry p = st.player(en.getKey());
            if (at != null && p != null && (now / 1000) % 2 == 0) {
                s.broadcast(Msg.TAUNT, Map.of("name", p.name, "s", -2, "x", at[0], "y", at[1], "z", at[2], "sonar", true), null);
            }
        }
    }

    private void onPuzzle(PlayerEntry p, Envelope e) {
        GameState st = st();
        if (!st.settings.puzzle || st.phase != Phase.SEEK || p.role != Role.HIDER || p.found) return;
        long now = now();
        if ("open".equals(e.s("state"))) {
            Long last = puzzleOpen.get(p.id);
            if (last == null || now - last > 5000) puzzleStart.put(p.id, now);
            puzzleOpen.put(p.id, now);
            return;
        }
        Long start = puzzleStart.remove(p.id);
        puzzleOpen.remove(p.id);
        Long done = puzzleDone.get(p.id);
        if (start == null || now - start < 3000) return; // nobody solves it that fast
        if (done != null && now - done < 120_000) {
            s.sendPrivate(Msg.TOAST, Map.of("text", Tr.t("hideandseek.msg.puzzle_done_but_you_can"), "color", 0xFF888888), p.id);
            return;
        }
        puzzleDone.put(p.id, now);
        p.stats.tasks++;
        award(p, 5, Tr.t("hideandseek.msg.wiring_puzzle"));
        giveItem(p);
    }

    private void clearTasks() {
        GameState st = st();
        st.beacons = new ArrayList<>();
        st.taskUntil = 0;
        st.capture = null;
        st.coinSpots = new ArrayList<>();
        st.seekerBeacon = null;
        st.bounty = null;
        visited.clear();
        puzzleOpen.clear();
        puzzleStart.clear();
        for (PlayerEntry p : st.players) {
            p.taskDone = false;
            p.capture = 0;
        }
    }

    /** Every hider still hiding makes a short sound where they are. */
    private void sonar() {
        for (PlayerEntry p : st().players) {
            if (p.role != Role.HIDER || p.found) continue;
            double[] pos = lastPos.get(p.id);
            if (pos != null) s.broadcast(Msg.TAUNT, Map.of("name", p.name, "s", -1, "x", pos[0], "y", pos[1], "z", pos[2], "sonar", true), null);
        }
    }

    /**
     * Seek stage 4: every player gets only their own distances to the others, rounded to 5 blocks.
     * Coordinates are no longer in the snapshot. (Everyone in the room shares the key, so a modified
     * client could still read other players' rows; this only stops handing out exact positions.)
     */
    private void sendDistances(GameState st) {
        for (PlayerEntry to : st.players) {
            double[] me = lastPos.get(to.id);
            if (!to.hasMod || me == null) continue;
            Map<String, Integer> d = new HashMap<>();
            for (PlayerEntry q : st.players) {
                double[] o = lastPos.get(q.id);
                if (q == to || o == null || q.role == Role.SPECTATOR) continue;
                double dist = Math.sqrt(Math.pow(me[0] - o[0], 2) + Math.pow(me[1] - o[1], 2) + Math.pow(me[2] - o[2], 2));
                d.put(q.id.toString(), (int) (Math.round(dist / 5) * 5));
            }
            if (!d.isEmpty()) s.sendPrivate(Msg.DISTANCES, d, to.id);
        }
    }

    /** Tells clients which map tiles exist, so they can download what they are missing. */
    public void sendTileIndex(UUID to) {
        lastTileIndex = now();
        if (st().packName == null) return;
        Object body = MapShare.buildIndex(st().packName);
        if (body != null) s.broadcast(Msg.TILE_INDEX, body, to);
    }

    private void onPhaseTimeout() {
        GameState st = st();
        switch (st.phase) {
            case SPIN -> afterSeekerSpin();
            case GATHER -> startHiding();
            case PICK_AREA -> finishPick();
            case HIDE -> {
                setPhase(Phase.SEEK, st.settings.seekSeconds * 1000L);
                st.stageMs = SeekStages.intervalMs(st.settings);
                st.events = SeekStages.plan(st.settings, rnd);
                st.seekStage = 0;
                foundAt.clear();
                for (PlayerEntry p : st.players) if (st.hunts(p)) giveBalls(p);
                clearTasks();
                Zone cz = st.zone();
                if (cz != null) for (int i = 0; i < st.settings.coins; i++) st.coinSpots.add(com.hideandseek.map.Geometry.randomInside(cz.points, rnd, 2));
                lastForced = now();
                recordSpots();
                toast(Tr.t("hideandseek.msg.the_seeker_has_been_released"), 0xFFEF5350);
            }
            case SEEK -> endRound(false);
            case REVEAL -> toLobby();
            default -> st.phaseEnd = 0;
        }
    }

    private void setPhase(Phase p, long durationMs) {
        setPhaseUntil(p, durationMs > 0 ? now() + durationMs : 0);
    }

    private void setPhaseUntil(Phase p, long endAt) {
        GameState st = st();
        st.phase = p;
        st.phaseStart = now();
        st.phaseEnd = endAt;
        dirty = true;
    }

    // ------------------------------------------------------------------ round flow

    private List<PlayerEntry> participants() {
        return st().participants();
    }

    public void startRound() {
        GameState st = st();
        if (st.zones.isEmpty()) {
            s.localToast(Tr.t("hideandseek.msg.your_map_pack_has_no"), 0xFFFF5555);
            return;
        }
        List<PlayerEntry> pool = participants();
        if (pool.size() < 2) {
            s.localToast(Tr.t("hideandseek.msg.you_need_at_least_players"), 0xFFFF5555);
            return;
        }
        if (st.settings.readyCheck && !forceStart) {
            List<String> notReady = new ArrayList<>();
            for (PlayerEntry p : pool) if (p.hasMod && !p.ready && !p.id.equals(s.selfId())) notReady.add(p.name);
            if (!notReady.isEmpty()) {
                s.localToast(Tr.t("hideandseek.msg.not_ready_click_start_again", String.join(", ", notReady)), 0xFFFFAA00);
                forceStart = true;
                return;
            }
        }
        forceStart = false;
        longestHit = 0;
        longestHitBy = null;
        tauntUsed.clear();
        trails.clear();
        decoys.clear();
        closest.clear();
        st.highlights = new ArrayList<>();
        lastPowerupGift = 0;
        for (PlayerEntry p : st.players) {
            p.found = false;
            p.outside = false;
            p.points = 0;
            p.coins = 0;
            p.fx.clear();
            p.items.clear();
            p.balls = -1;
            p.ballNext = 0;
            p.disguise = null;
            p.role = pool.contains(p) ? Role.HIDER : Role.SPECTATOR;
        }
        st.seeker = null;
        st.seekerIds.clear();
        st.hidersAtStart = 0;
        if (st.settings.mode == Settings.Mode.TEAMS) {
            // no wheel: everyone hides and hunts, split into two teams
            List<PlayerEntry> shuffled = new ArrayList<>(pool);
            Collections.shuffle(shuffled, rnd);
            for (int i = 0; i < shuffled.size(); i++) {
                shuffled.get(i).team = i % 2 + 1;
                shuffled.get(i).role = Role.HIDER;
            }
            st.hidersAtStart = pool.size();
            toast(Tr.t("hideandseek.msg.teams_vs", teamNames(1), teamNames(2)), 0xFFFFD54F);
            st.round++;
            st.zoneId = -1;
            st.votes.clear();
            st.result = null;
            clearSpots();
            startPick();
            return;
        }
        for (PlayerEntry p : st.players) p.team = 0;
        if (!spinForSeeker()) return;
        st.zoneId = -1;
        st.votes.clear();
        st.result = null;
        st.round++;
        lastTaunt.clear();
        lastThrow.clear();
        clearSpots();
    }

    /** Set when the host was told who isn't ready: the next Start click starts anyway. */
    private boolean forceStart;

    /**
     * Spins the wheel for the next seeker among the players who aren't seekers yet.
     * Weighted lottery: the wheel slices are sized by each player's chance.
     * @return false if nobody is left to pick
     */
    private boolean spinForSeeker() {
        GameState st = st();
        List<PlayerEntry> pool = new ArrayList<>(participants());
        pool.removeIf(p -> st.seekerIds.contains(p.id));
        List<String> labels = new ArrayList<>();
        List<Float> weights = new ArrayList<>();
        List<PlayerEntry> wheel = new ArrayList<>();
        int total = 0;
        for (PlayerEntry p : pool) {
            int w = st.seekerWeight(p, pool);
            if (w <= 0) continue;
            wheel.add(p);
            labels.add(p.name);
            weights.add((float) w);
            total += w;
        }
        if (total <= 0) return false;
        int ticket = rnd.nextInt(total);
        int winner = 0;
        for (int i = 0; i < wheel.size(); i++) {
            ticket -= Math.round(weights.get(i));
            if (ticket < 0) {
                winner = i;
                break;
            }
        }
        PlayerEntry chosen = wheel.get(winner);
        String kind = st.settings.mode == Settings.Mode.SARDINES ? "sardine" : "seeker";
        st.spin = SpinInfo.create(kind, labels, weights, winner, now() + 800, 6500, rnd);
        st.pendingSeeker = chosen.id;
        setPhaseUntil(Phase.SPIN, st.spin.endAt() + 2500);
        return true;
    }

    /** How many seekers this round gets: the setting, but always leaving at least one hider. */
    private int seekersWanted() {
        GameState st = st();
        if (st.settings.mode == Settings.Mode.SARDINES || st.settings.mode == Settings.Mode.TEAMS) return 1;
        return Math.max(1, Math.min(st.settings.seekers, participants().size() - 1));
    }

    private void afterSeekerSpin() {
        GameState st = st();
        LOG.info("Wheel picked: {}", st.nameOf(st.pendingSeeker));
        PlayerEntry chosen = st.player(st.pendingSeeker);
        if (chosen != null) {
            st.seekerIds.add(chosen.id);
            if (st.seeker == null) st.seeker = chosen.id;
        }
        if (st.seekerIds.size() < seekersWanted() && spinForSeeker()) {
            toast(Tr.t("hideandseek.msg.is_a_seeker_spinning_again", st.nameOf(chosen == null ? null : chosen.id)), 0xFFFFD54F);
            return;
        }
        st.lastSeeker = st.seeker;
        assignRoles();
        // fair odds: everyone who wasn't picked gets an extra ticket, the seekers start over
        for (PlayerEntry p : participants()) p.tickets = st.seekerIds.contains(p.id) ? 1 : Math.min(p.tickets + 1, 20);
        st.hidersAtStart = 0;
        st.hidersAtStart = st.hidersTotal();
        toast(switch (st.settings.mode) {
            case SARDINES -> Tr.t("hideandseek.msg.sardine_hides", st.seekerNames());
            default -> Tr.t(st.seekerIds.size() > 1 ? "hideandseek.msg.are_the_seekers" : "hideandseek.msg.is_the_seeker", st.seekerNames());
        }, 0xFFFFD54F);
        startPick();
    }

    /** Roles once the wheel is done; game modes change who seeks. */
    private void assignRoles() {
        GameState st = st();
        List<PlayerEntry> pool = participants();
        for (PlayerEntry p : pool) {
            boolean picked = st.seekerIds.contains(p.id);
            p.role = st.settings.mode == Settings.Mode.SARDINES ? (picked ? Role.HIDER : Role.SEEKER)
                    : picked ? Role.SEEKER : Role.HIDER;
        }
    }

    private void startPick() {
        GameState st = st();
        st.votes.clear();
        st.spin = null;
        switch (st.settings.pickMode) {
            case RANDOM -> {
                List<String> labels = new ArrayList<>();
                for (Zone z : st.zones) labels.add(z.label());
                st.spin = SpinInfo.create("zone", labels, rnd.nextInt(st.zones.size()), now() + 800, 5500, rnd);
                setPhaseUntil(Phase.PICK_AREA, st.spin.endAt() + 2500);
            }
            case VOTE -> setPhase(Phase.PICK_AREA, st.settings.voteSeconds * 1000L);
            case HOST -> setPhase(Phase.PICK_AREA, 0);
        }
    }

    /** Ends the area selection (timer ran out, everybody voted, or host pressed "end vote"). */
    public void finishPick() {
        GameState st = st();
        if (st.phase != Phase.PICK_AREA) return;
        int chosen;
        if (st.settings.pickMode == Settings.PickMode.RANDOM && st.spin != null) {
            chosen = st.zones.get(st.spin.winner).id;
            Integer forced = Integer.getInteger("hideandseek.zone"); // test hook: always this area
            if (forced != null && st.zoneById(forced) != null) chosen = forced;
        } else {
            Map<Integer, Integer> tally = new HashMap<>();
            for (int v : st.votes.values()) tally.merge(v, 1, Integer::sum);
            int best = -1;
            List<Integer> top = new ArrayList<>();
            for (Map.Entry<Integer, Integer> en : tally.entrySet()) {
                if (st.zoneById(en.getKey()) == null) continue;
                if (en.getValue() > best) {
                    best = en.getValue();
                    top.clear();
                }
                if (en.getValue() == best) top.add(en.getKey());
            }
            if (top.isEmpty()) {
                if (st.settings.pickMode == Settings.PickMode.HOST) return; // host must click
                chosen = st.zones.get(rnd.nextInt(st.zones.size())).id;
            } else {
                chosen = top.get(rnd.nextInt(top.size()));
            }
        }
        pickZone(chosen);
    }

    /** Host picks an area directly (works in every pick mode). */
    public void pickZone(int id) {
        GameState st = st();
        Zone z = st.zoneById(id);
        if (z == null || st.phase != Phase.PICK_AREA) return;
        st.zoneId = id;
        st.spin = null;
        toast(Tr.t("hideandseek.msg.area", z.label()), 0xFF4FC3F7);
        inZoneAt.clear();
        if (st.settings.gather) setPhase(Phase.GATHER, st.settings.travelSeconds * 1000L);
        else startHiding();
    }

    public void startHiding() {
        GameState st = st();
        if (st.zone() == null || st.phase == Phase.HIDE || st.phase == Phase.SEEK) return;
        setPhase(Phase.HIDE, st.settings.hideSeconds * 1000L);
        toast(Tr.t("hideandseek.msg.hide_seconds", st.settings.hideSeconds), 0xFF66BB6A);
    }

    private void endRound(boolean seekerWon) {
        GameState st = st();
        if (st.phase == Phase.SEEK) {
            trackClosest(st);
            for (PlayerEntry p : st.players) {
                if (p.role == Role.SPECTATOR) continue;
                p.stats.rounds++;
                if (p.role == Role.HIDER && !p.found) {
                    survivalPoints(p);
                    p.stats.roundsSurvived++;
                    award(p, 10, Tr.t("hideandseek.msg.survived_the_round"));
                }
            }
        }
        switch (st.settings.mode) {
            case TEAMS -> {
                int red = teamPoints(1), blue = teamPoints(2);
                boolean redOut = teamAlive(1) == 0, blueOut = teamAlive(2) == 0;
                String why = redOut ? Tr.t("hideandseek.msg.red_all_tagged") : blueOut ? Tr.t("hideandseek.msg.blue_all_tagged") : "";
                st.result = red == blue ? Tr.t("hideandseek.msg.teams_draw", red, why)
                        : Tr.t(red > blue ? "hideandseek.msg.red_wins" : "hideandseek.msg.blue_wins", Math.max(red, blue), Math.min(red, blue), why);
            }
            case SARDINES -> {
                List<String> seekersLeft = new ArrayList<>();
                for (PlayerEntry p : st.players) if (p.role == Role.SEEKER) seekersLeft.add(p.name);
                st.result = seekersLeft.size() == 1 ? Tr.t("hideandseek.msg.last_seeker_loses", seekersLeft.get(0))
                        : Tr.t("hideandseek.msg.still_seeking", String.join(", ", seekersLeft));
            }
            case HOT_POTATO -> {
                List<String> it = new ArrayList<>();
                for (PlayerEntry p : st.players) {
                    if (p.role == Role.SEEKER) it.add(p.name);
                    else if (p.role == Role.HIDER) award(p, 10, Tr.t("hideandseek.msg.not_holding_the_potato"));
                }
                st.result = Tr.t("hideandseek.msg.left_holding_potato", String.join(", ", it));
            }
            default -> {
                if (seekerWon) {
                    st.result = st.infection() ? Tr.t("hideandseek.msg.everyone_infected") : Tr.t("hideandseek.msg.found_everyone", st.seekerNames());
                } else {
                    List<String> left = new ArrayList<>();
                    for (PlayerEntry p : st.players) if (p.role == Role.HIDER && !p.found) left.add(p.name);
                    st.result = Tr.t(st.infection() ? "hideandseek.msg.survivors_win" : "hideandseek.msg.hiders_win", String.join(", ", left));
                }
            }
        }
        finishRound(st);
        setPhase(Phase.REVEAL, 20000);
        LOG.info("Round over [{}]: {}", st.settings.mode, st.result);
    }

    private void toLobby() {
        GameState st = st();
        st.spin = null;
        st.votes.clear();
        st.seeker = null;
        st.pendingSeeker = null;
        st.seekerIds.clear();
        st.hidersAtStart = 0;
        st.events = new ArrayList<>();
        st.seekStage = 0;
        clearTasks();
        for (PlayerEntry p : st.players) {
            p.outside = false;
            p.found = false;
            p.ready = false;
            if (p.role == Role.SEEKER) p.role = Role.HIDER;
        }
        clearSpots();
        setPhase(Phase.LOBBY, 0);
    }

    public void stopRound() {
        toLobby();
        toast(Tr.t("hideandseek.msg.the_host_stopped_the_round"), 0xFFAAAAAA);
    }

    // ------------------------------------------------------------------ host UI actions

    public void setPack(MapPack pack) {
        GameState st = st();
        if (st.phase != Phase.LOBBY) return;
        st.packName = pack.name;
        st.zones = new ArrayList<>();
        for (Zone z : pack.zones) {
            if (z.points.size() >= 3) st.zones.add(Session.GSON.fromJson(Session.GSON.toJson(z), Zone.class));
        }
        st.zoneId = -1;
        dirty = true;
        tileSender.clear();
        sendTileIndex(null);
    }

    public void toggleFound(UUID id) {
        PlayerEntry p = st().player(id);
        if (p == null) return;
        if (p.role == Role.HIDER && !p.found) {
            markFound(p, Tr.t("hideandseek.msg.by_host"), null);
        } else if (p.found && (p.role == Role.HIDER || (p.role == Role.SEEKER && !p.id.equals(st().seeker)))) {
            p.found = false; // undo, also turns an infected player back into a hider
            p.role = Role.HIDER;
            dirty = true;
        }
    }

    public void removePlayer(UUID id) {
        GameState st = st();
        if (id.equals(st.hostId)) return;
        st.players.removeIf(p -> p.id.equals(id));
        dirty = true;
    }

    public void addPlayer(UUID id, String name) {
        GameState st = st();
        if (st.player(id) != null || st.playerByName(name) != null) return;
        PlayerEntry p = new PlayerEntry(id, name, false);
        p.role = st.phase == Phase.LOBBY ? Role.HIDER : Role.SPECTATOR;
        st.players.add(p);
        dirty = true;
    }

    // ------------------------------------------------------------------ requests from clients

    public void handle(Envelope e) {
        GameState st = st();
        UUID from = e.f;
        PlayerEntry p = st.player(from);
        // Until a player has joined with their key, JOIN is the only request we take from that uuid.
        if (p != null && p.pk == null && !from.equals(s.selfId()) && !Msg.JOIN.equals(e.t)) return;
        if (p == null && !Msg.JOIN.equals(e.t) && !Msg.PING.equals(e.t)) return;
        if (p != null) {
            lastSeen.put(from, now());
            // a player we thought was gone is talking to us again
            if (!p.hasMod && !Msg.JOIN.equals(e.t) && !Msg.LEAVE.equals(e.t)) {
                p.hasMod = true;
                dirty = true;
                system(Tr.t("hideandseek.msg.reconnected", p.name));
            }
        }
        switch (e.t) {
            case Msg.JOIN -> {
                // Clients resend JOIN until they get a snapshot (and after a host handover): announce only real joins.
                boolean wasHere = p != null && p.hasMod;
                // Someone else's key for a player who is still connected: an impersonation attempt.
                // A player who restarted with a new key gets in once they're marked as gone.
                if (p != null && p.pk != null && !p.pk.equals(e.k) && p.hasMod) {
                    LOG.warn("Rejected JOIN as {} with a different key", p.name);
                    return;
                }
                // A connected player's name can't be taken by someone else.
                PlayerEntry sameName = st.playerByName(e.n);
                if (sameName != null && !sameName.id.equals(from) && sameName.hasMod) {
                    LOG.warn("Rejected JOIN: the name {} is already in the room", e.n);
                    return;
                }
                if (p == null) {
                    PlayerEntry byName = sameName;
                    if (byName != null && !byName.hasMod && (byName.pk == null || byName.pk.equals(e.k))) {
                        byName.id = from;
                        p = byName;
                    } else {
                        p = new PlayerEntry(from, e.n, true);
                        p.role = st.phase == Phase.LOBBY ? Role.HIDER : Role.SPECTATOR;
                        SessionScores.restore(s.code(), p);
                        st.players.add(p);
                    }
                }
                String ver = e.s("ver");
                if (!wasHere && ver != null && !ver.equals(s.modVersion())) {
                    toast(Tr.t("hideandseek.msg.has_mod_version_the_host", e.n, ver, s.modVersion()), 0xFFFF7043);
                }
                if (!wasHere) {
                    system(Tr.t(p.role == Role.SPECTATOR ? "hideandseek.msg.joined_watching" : "hideandseek.msg.joined_the_room", e.n));
                }
                lastSeen.put(from, now());
                p.hasMod = true;
                p.name = e.n;
                p.pk = e.k;
                p.dk = e.d;
                p.ver = e.s("ver");
                dirty = true;
                sendTileIndex(from);
            }
            case Msg.TILE_REQ -> {
                if (p == null || st.packName == null || !st.packName.equals(e.s("pack"))) return;
                com.google.gson.JsonObject b = e.body();
                if (b.has("keys")) b.getAsJsonArray("keys").forEach(k -> tileSender.queue(k.getAsString()));
            }
            case Msg.LEAVE -> {
                if (p == null) return;
                if (st.phase == Phase.LOBBY) st.players.remove(p);
                else p.hasMod = false;
                lastSeen.remove(from);
                system(Tr.t("hideandseek.msg.left_the_room", p.name));
                dirty = true;
            }
            case Msg.PUZZLE -> {
                if (p != null) onPuzzle(p, e);
            }
            case Msg.USE_ITEM -> {
                if (p != null && st.phase == Phase.SEEK) useItem(p, e);
            }
            case Msg.DISGUISE -> {
                if (p == null || !st.settings.props || p.role != Role.HIDER || p.found) return;
                if (st.phase != Phase.HIDE && st.phase != Phase.SEEK && st.phase != Phase.GATHER && st.phase != Phase.PICK_AREA) return;
                String d = e.s("id");
                if (!Props.allowed(d, st.settings.propsAny)) return;
                p.disguise = d;
                dirty = true;
            }
            case Msg.READY -> {
                if (p == null || st.phase != Phase.LOBBY) return;
                p.ready = e.bool("ready");
                forceStart = false;
                dirty = true;
            }
            case Msg.WHEEL_REQ -> {
                if (p != null && s instanceof Session ss) WheelArt.onRequest(ss, e.l("crc"));
            }
            case Msg.PING -> s.broadcast(Msg.PONG, Map.of("t0", e.l("t0"), "h", now()), from);
            case Msg.VOTE -> {
                if (p == null || st.phase != Phase.PICK_AREA || st.settings.pickMode == Settings.PickMode.RANDOM) return;
                int zone = e.i("zone", -1);
                if (st.zoneById(zone) == null) return;
                st.votes.put(from.toString(), zone);
                dirty = true;
                if (st.settings.pickMode == Settings.PickMode.VOTE && everyoneVoted()) finishPick();
            }
            case Msg.POS -> {
                if (p == null) return;
                double[] np = {e.d("x"), e.d("y"), e.d("z")};
                double[] old = lastPos.get(from);
                Long oldAt = posAt.get(from);
                long t = now();
                if (old != null && oldAt != null && t - oldAt >= 150 && t - oldAt <= 3000) {
                    double dt = t - oldAt, max = 0.012; // 12 blocks/s: faster than sprint-jumping
                    double[] v = {(np[0] - old[0]) / dt, (np[1] - old[1]) / dt, (np[2] - old[2]) / dt};
                    double sp = Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
                    if (sp > max) for (int i = 0; i < 3; i++) v[i] *= max / sp;
                    vel.put(from, v);
                }
                lastPos.put(from, np);
                posAt.put(from, t);
                taskPosition(p, np);
                if (st.phase == Phase.HIDE || st.phase == Phase.SEEK) {
                    List<double[]> tr = trails.computeIfAbsent(from, k -> new ArrayList<>());
                    if (tr.isEmpty() || t - tr.get(tr.size() - 1)[3] >= 900) {
                        tr.add(new double[]{np[0], np[1], np[2], t});
                        if (tr.size() > 4000) tr.remove(0);
                    }
                }
                checkSpot(p, lastPos.get(from));
                if (e.bool("in") && st.zone() != null) inZoneAt.put(from, now());
                else inZoneAt.remove(from);
            }
            case Msg.FLYING -> {
                if (p == null) return;
                Long last = lastFlyToast.get(from);
                if (last != null && now() - last < 15000) return;
                lastFlyToast.put(from, now());
                toast(Tr.t("hideandseek.msg.tried_to_fly_blocked", p.name), 0xFFFF5555);
            }
            case Msg.FREECAM -> {
                if (p == null) return;
                Long last = lastCamToast.get(from);
                if (last != null && now() - last < 15000) return;
                lastCamToast.put(from, now());
                toast(Tr.t("hideandseek.msg.tried_to_use_freecam_blocked", p.name), 0xFFFF5555);
            }
            case Msg.CHAT -> {
                if (p == null) return;
                String text = PartyChat.clean(e.s("text"));
                if (text.isEmpty()) return;
                long now = now();
                Long last = lastChat.get(from);
                if (last != null && now - last < 500) return; // no flooding the relay
                lastChat.put(from, now);
                s.broadcast(Msg.CHAT_MSG, Map.of("name", p.name, "id", p.id.toString(), "text", text), null);
            }
            case Msg.OUT -> {
                if (p == null || p.role == Role.SPECTATOR || (p.role == Role.HIDER && p.found)) return;
                if (st.phase != Phase.HIDE && st.phase != Phase.SEEK) return;
                p.outside = true;
                dirty = true;
                toast(Tr.t("hideandseek.msg.left_the_area", p.name), 0xFFFF5555);
                if (p.role != Role.HIDER) return;
                switch (st.settings.outPenalty) {
                    case REVEAL -> {
                        double[] at = lastPos.getOrDefault(from, new double[]{e.d("x"), e.d("y"), e.d("z")});
                        for (PlayerEntry q : st.players) {
                            if (q.role == Role.SEEKER) s.sendPrivate(Msg.REVEAL_POS, Map.of("name", p.name, "x", at[0], "y", at[1], "z", at[2]), q.id);
                        }
                    }
                    case FOUND -> {
                        if (st.phase == Phase.SEEK) markFound(p, Tr.t("hideandseek.msg.by_leaving"), null);
                    }
                    default -> { }
                }
            }
            case Msg.BACK_IN -> {
                if (p == null || !p.outside) return;
                p.outside = false;
                dirty = true;
                toast(Tr.t("hideandseek.msg.is_back_in_the_area", p.name), 0xFFAAAAAA);
            }
            case Msg.TAUNT_REQ -> {
                if (p == null || p.role != Role.HIDER || p.found || st.phase != Phase.SEEK) return;
                double[] at = lastPos.get(from); // where the host last saw them, not where they say they are
                if (at == null) return;
                long now = now();
                Long last = lastTaunt.get(from);
                if (last != null && now - last < 1000) return; // no spamming the relay
                int idx = Math.floorMod(e.i("s", 0), Taunts.COUNT);
                long[] used = tauntUsed.computeIfAbsent(from, k -> new long[Taunts.COUNT]);
                if (now - used[idx] < Taunts.cooldownMs(idx) - 500) return; // that taunt is still cooling down
                used[idx] = now;
                lastTaunt.put(from, now);
                s.broadcast(Msg.TAUNT, tauntBody(p, idx, at, false), null);
                p.stats.taunts++;
                if (st.settings.tauntPoints) {
                    double d = nearestSeekerDist(at);
                    int pts = Taunts.tier(idx) * Taunts.closeness(d);
                    award(p, pts, d < 1e8 ? Tr.t("hideandseek.msg.taunt_near", (int) d) : Tr.t("hideandseek.msg.taunt"));
                }
            }
            case Msg.THROW -> {
                if (st.phase != Phase.SEEK || !st.settings.tagBall || p == null || !TagBall.mayThrow(st, p)) return;
                long now = now();
                Long last = lastThrow.get(from);
                if (last != null && now - last < TagBall.COOLDOWN_MS - 300) return;
                if (p.balls == 0) return; // out of balls
                lastThrow.put(from, now);
                if (p.balls > 0) {
                    p.balls--;
                    if (p.ballNext == 0) p.ballNext = now + st.settings.ballRecharge * 1000L;
                    dirty = true;
                }
                p.stats.throwsMade++;
                int n = 1;
                if (e.i("n", 1) > 1 && p.has(Powerups.SCATTER, now)) {
                    p.fx.remove(Powerups.SCATTER);
                    dirty = true;
                    n = 5;
                }
                s.broadcast(Msg.THROWN, Map.of("by", from.toString(), "x", e.d("x"), "y", e.d("y"), "z", e.d("z"),
                        "vx", e.d("vx"), "vy", e.d("vy"), "vz", e.d("vz"), "n", n), null);
            }
            case Msg.FOUND_CLAIM -> {
                if (st.phase != Phase.SEEK || !st.hunts(p)) return;
                if ("decoy".equals(e.s("via"))) {
                    UUID owner = decoys.remove(e.s("decoy"));
                    if (owner == null) return;
                    s.broadcast(Msg.DECOY_GONE, Map.of("id", e.s("decoy")), null);
                    toast(Tr.t("hideandseek.msg.tagged_s_decoy", p.name, st.nameOf(owner)), 0xFFCE93D8);
                    PlayerEntry o = st.player(owner);
                    if (o != null) award(o, 3, Tr.t("hideandseek.msg.your_decoy_fooled", p.name));
                    return;
                }
                String id = e.s("id");
                PlayerEntry target = null;
                try {
                    if (id != null) target = st.player(UUID.fromString(id));
                } catch (IllegalArgumentException ignored) {
                }
                if (target == null) target = st.playerByName(e.s("name"));
                if (!st.canTag(p, target)) return;
                String via = e.s("via");
                if (target.has(Powerups.SHIELD, now())) {
                    target.fx.remove(Powerups.SHIELD);
                    dirty = true;
                    toast(Tr.t("hideandseek.msg.s_shield_blocked_a_tag", target.name), 0xFF81D4FA);
                    return;
                }
                if ("ball".equals(via) && !st.settings.tagBall) return;
                // Positions are timestamped: predict where both players are now, and only allow
                // as much slack as their reports are old (a walking player covers ~4.3 blocks a second).
                double limit = "ball".equals(via) ? 80 : "menu".equals(via) ? 15 : 6;
                double[] a = predicted(from), b = predicted(target.id);
                if (a != null && b != null) {
                    double ageS = (age(from) + age(target.id)) / 1000.0;
                    double slack = 2 + Math.min(8, 4.3 * ageS);
                    if (Math.hypot(Math.hypot(a[0] - b[0], a[1] - b[1]), a[2] - b[2]) > limit + slack) return;
                }
                String by = st.nameOf(from);
                PlayerEntry finder = st.player(from);
                if ("ball".equals(via)) {
                    by = Tr.t("hideandseek.msg.by_ball", by, e.i("dist", 0));
                    if (finder != null) {
                        finder.stats.hits++;
                        finder.stats.longestHit = Math.max(finder.stats.longestHit, e.i("dist", 0));
                        if (e.i("dist", 0) > longestHit) {
                            longestHit = e.i("dist", 0);
                            longestHitBy = Tr.t("hideandseek.msg.x_hit_y", finder.name, target.name);
                        }
                    }
                } else if ("menu".equals(via)) by = Tr.t("hideandseek.msg.by_menu", by);
                onTag(finder, target, by);
            }
            case Msg.SELF_FOUND -> {
                if (p != null && st.phase == Phase.SEEK && p.role == Role.HIDER) markFound(p, Tr.t("hideandseek.msg.by_themselves"), null);
            }
            default -> { }
        }
    }

    // ------------------------------------------------------------------ powerups

    /** Hands a random powerup that fits the player's role (if they have room). Returns its id or null. */
    String giveItem(PlayerEntry p) {
        GameState st = st();
        if (p.items.size() >= Powerups.MAX_HELD || st.settings.powerups == Settings.Powerups.OFF) return null;
        List<String> pool = st.hunts(p) && p.role == Role.SEEKER ? Powerups.SEEKER
                : p.role == Role.HIDER && !p.found ? Powerups.HIDER : null;
        if (st.settings.mode == Settings.Mode.TEAMS && !p.found) pool = Powerups.HIDER;
        if (pool == null) return null;
        String id = pool.get(rnd.nextInt(pool.size()));
        p.items.add(id);
        dirty = true;
        s.sendPrivate(Msg.TOAST, Map.of("text", Tr.t("hideandseek.msg.new_powerup_press_v", Tr.t("hideandseek.powerup." + id)), "color", 0xFF81D4FA), p.id);
        return id;
    }

    private void powerupTick(GameState st, long now) {
        if (st.phase != Phase.SEEK) return;
        // timed gifts
        if (st.settings.powerups == Settings.Powerups.TIMED && now - Math.max(lastPowerupGift, st.phaseStart) >= st.settings.powerupEvery * 1000L) {
            lastPowerupGift = now;
            for (PlayerEntry p : st.players) if (p.hasMod) giveItem(p);
        }
        for (PlayerEntry p : st.players) {
            // expired effects drop out of the snapshot
            if (p.fx.values().removeIf(t -> t <= now)) dirty = true;
            double[] at = predicted(p.id);
            if (at == null) continue;
            if (p.has(Powerups.RADAR, now)) {
                double[] sk = nearest(at, q -> q.role == Role.SEEKER);
                if (sk != null) {
                    double yaw = Math.toDegrees(Math.atan2(-(sk[0] - at[0]), sk[2] - at[2]));
                    s.sendPrivate(Msg.RADAR, Map.of("yaw", yaw), p.id);
                }
            }
            if (p.has(Powerups.HEARTBEAT, now)) {
                double[] h = nearest(at, q -> q.role == Role.HIDER && !q.found);
                double d = h == null ? 1e9 : dist(at, h);
                int level = d < 10 ? 3 : d < 25 ? 2 : d < 50 ? 1 : 0;
                s.sendPrivate(Msg.HEARTBEAT, Map.of("level", level), p.id);
            }
        }
        // decoys disappear after a while
        if (!decoys.isEmpty() && now - st.phaseStart > 0) {
            decoys.entrySet().removeIf(en -> {
                long born = Long.parseLong(en.getKey().substring(en.getKey().indexOf('-') + 1));
                if (now - born < Powerups.DECOY_MS) return false;
                s.broadcast(Msg.DECOY_GONE, Map.of("id", en.getKey()), null);
                return true;
            });
        }
    }

    private static double dist(double[] a, double[] b) {
        return Math.sqrt(Math.pow(a[0] - b[0], 2) + Math.pow(a[1] - b[1], 2) + Math.pow(a[2] - b[2], 2));
    }

    /** Position of the nearest player matching the filter, or null. */
    private double[] nearest(double[] at, java.util.function.Predicate<PlayerEntry> filter) {
        double best = 1e18;
        double[] out = null;
        for (PlayerEntry q : st().players) {
            if (!filter.test(q)) continue;
            double[] o = predicted(q.id);
            if (o == null) continue;
            double d = dist(at, o);
            if (d < best && d > 1e-6) {
                best = d;
                out = o;
            }
        }
        return out;
    }

    private void useItem(PlayerEntry p, Envelope e) {
        GameState st = st();
        String id = e.s("item");
        if (id == null || !p.items.contains(id)) return;
        long now = now();
        double[] at = predicted(p.id);
        boolean hider = p.role == Role.HIDER && !p.found || st.settings.mode == Settings.Mode.TEAMS && !p.found;
        boolean seeker = p.role == Role.SEEKER;
        if (Powerups.HIDER.contains(id) && !hider) return;
        if (Powerups.SEEKER.contains(id) && !seeker) return;
        switch (id) {
            case Powerups.GHOST -> p.fx.put(id, now + Powerups.GHOST_MS);
            case Powerups.SHIELD -> p.fx.put(id, now + Powerups.SHIELD_MS);
            case Powerups.RADAR -> p.fx.put(id, now + Powerups.RADAR_MS);
            case Powerups.HEARTBEAT -> p.fx.put(id, now + Powerups.HEARTBEAT_MS);
            case Powerups.XRAY -> p.fx.put(id, now + Powerups.XRAY_MS);
            case Powerups.SCATTER -> p.fx.put(id, now + Powerups.SCATTER_MS);
            case Powerups.SLOW -> {
                for (PlayerEntry q : st.players) if (q.role == Role.SEEKER) q.fx.put(id, now + Powerups.SLOW_MS);
                toast(Tr.t("hideandseek.msg.slowed_the_seekers_down", p.name), 0xFF81D4FA);
            }
            case Powerups.SONAR -> {
                toast(Tr.t("hideandseek.msg.used_sonar", p.name), 0xFF81D4FA);
                sonar();
            }
            case Powerups.SMOKE -> {
                if (at == null) return;
                s.broadcast(Msg.SMOKE, Map.of("id", p.id + "-" + now, "x", at[0], "y", at[1], "z", at[2]), null);
            }
            case Powerups.SCANNER -> {
                if (at == null) return;
                int n = 0;
                for (PlayerEntry q : st.players) {
                    double[] o = predicted(q.id);
                    if (q.role == Role.HIDER && !q.found && o != null && dist(at, o) <= Powerups.SCANNER_RANGE) n++;
                }
                s.sendPrivate(Msg.TOAST, Map.of("text", Tr.t(n == 1 ? "hideandseek.msg.scanner_one" : "hideandseek.msg.scanner_many", n, (int) Powerups.SCANNER_RANGE), "color", 0xFF81D4FA), p.id);
            }
            case Powerups.FOOTPRINTS -> {
                List<double[]> pts = new ArrayList<>();
                for (PlayerEntry q : st.players) {
                    if (q.role != Role.HIDER || q.found) continue;
                    List<double[]> tr = trails.get(q.id);
                    if (tr == null) continue;
                    for (double[] t : tr) if (now - t[3] <= 30_000) pts.add(new double[]{Math.round(t[0] * 10) / 10.0, Math.round(t[1] * 10) / 10.0, Math.round(t[2] * 10) / 10.0});
                }
                s.sendPrivate(Msg.FOOTPRINTS, Map.of("pts", pts), p.id);
            }
            case Powerups.DECOY, Powerups.VENTRILOQUIST -> {
                double[] target = {e.d("x"), e.d("y"), e.d("z")};
                double range = Powerups.DECOY.equals(id) ? Powerups.DECOY_RANGE : Powerups.VENTRILOQUIST_RANGE;
                if (at == null || dist(at, target) > range + 3) return;
                Zone z = st.zone();
                if (z != null && !z.contains(target[0], target[1], target[2])) {
                    s.sendPrivate(Msg.TOAST, Map.of("text", Tr.t("hideandseek.msg.that_spot_is_outside_the"), "color", 0xFF888888), p.id);
                    return;
                }
                if (Powerups.DECOY.equals(id)) {
                    String did = p.id.toString().substring(0, 8) + (decoyCounter++) + "-" + now;
                    decoys.put(did, p.id);
                    s.broadcast(Msg.DECOY, Map.of("id", did, "owner", p.id.toString(), "name", p.name,
                            "x", target[0], "y", target[1], "z", target[2], "yaw", e.d("yaw") + 180), null);
                } else {
                    int idx = new int[]{3, 5, 7}[rnd.nextInt(3)]; // a loud one
                    s.broadcast(Msg.TAUNT, tauntBody(p, idx, target, false), null);
                }
            }
            default -> {
                return;
            }
        }
        p.items.remove(id);
        dirty = true;
    }

    // ------------------------------------------------------------------ points and tag balls

    private int longestHit;
    private String longestHitBy;
    /** Closest any seeker came to each hider during the seek phase. */
    private final Map<UUID, Double> closest = new HashMap<>();

    /** Once a second during the seek phase: how close the seekers got to each hider. */
    private void trackClosest(GameState st) {
        if (st.phase != Phase.SEEK) return;
        for (PlayerEntry p : st.players) {
            if (p.role != Role.HIDER || p.found) continue;
            double[] at = lastPos.get(p.id);
            if (at == null) continue;
            double d = nearestSeekerDist(at);
            if (d < 1e8) closest.merge(p.id, d, Math::min);
        }
    }

    /** End of round: the fun facts, and everyone's trail for the reveal map. */
    private void finishRound(GameState st) {
        List<String> hl = new ArrayList<>();
        PlayerEntry longest = null;
        long longestMs = -1;
        for (PlayerEntry p : st.players) {
            if (p.role == Role.SPECTATOR || st.seekerIds.contains(p.id) || st.settings.mode == Settings.Mode.HOT_POTATO) continue;
            long ms = Math.min(now(), foundAt.getOrDefault(p.id, now())) - st.phaseStart;
            if (ms > longestMs) {
                longestMs = ms;
                longest = p;
            }
        }
        if (longest != null && longestMs > 0) hl.add(Tr.t("hideandseek.msg.longest_hidden", longest.name, com.hideandseek.ui.RenderUtil.time(longestMs)));
        PlayerEntry close = null;
        double closeD = 1e9;
        for (PlayerEntry p : st.players) {
            Double d = closest.get(p.id);
            if (d != null && !p.found && p.role == Role.HIDER && d < closeD) {
                closeD = d;
                close = p;
            }
        }
        if (close != null) hl.add(Tr.t("hideandseek.msg.closest_call_survived_a_seeker", close.name, String.format(java.util.Locale.ROOT, "%.1f", closeD)));
        if (longestHitBy != null) hl.add(Tr.t("hideandseek.msg.longest_tag_ball_hit_from", longestHitBy, longestHit));
        PlayerEntry top = null;
        for (PlayerEntry p : st.players) if (p.points > 0 && (top == null || p.points > top.points)) top = p;
        if (top != null) hl.add(Tr.t("hideandseek.msg.most_points_this_round", top.name, top.points));
        st.highlights = hl;
        // the reveal map: everyone's trail, at most ~250 points each
        List<Map<String, Object>> players = new ArrayList<>();
        for (PlayerEntry p : st.players) {
            List<double[]> tr = trails.get(p.id);
            if (tr == null || tr.isEmpty()) continue;
            int step = Math.max(1, tr.size() / 250);
            List<int[]> pts = new ArrayList<>();
            for (int i = 0; i < tr.size(); i += step) pts.add(new int[]{(int) Math.round(tr.get(i)[0]), (int) Math.round(tr.get(i)[2])});
            Map<String, Object> o = new HashMap<>();
            o.put("name", p.name);
            o.put("seeker", st.seekerIds.contains(p.id) || p.role == Role.SEEKER && !p.found);
            o.put("pts", pts);
            double[] spot = spots.get(p.id);
            if (spot != null) o.put("spot", new double[]{Math.round(spot[0]), Math.round(spot[2])});
            players.add(o);
        }
        if (!players.isEmpty()) s.broadcast(Msg.TRAILS, Map.of("round", st.round, "players", players), null);
    }

    /** Adds points (this round and the session) and tells the player why. */
    void award(PlayerEntry p, int pts, String why) {
        if (pts == 0) return;
        p.points += pts;
        p.score += pts;
        dirty = true;
        s.sendPrivate(Msg.TOAST, Map.of("text", Tr.t("hideandseek.msg.points", pts, why), "color", 0xFFFFE082), p.id);
    }

    /** A hider's time in the seek phase: 1 point per 30 seconds. Counted once, when found or at the end. */
    private void survivalPoints(PlayerEntry p) {
        GameState st = st();
        long ms = Math.max(0, Math.min(now(), foundAt.getOrDefault(p.id, now())) - st.phaseStart);
        p.stats.survivedMs += ms;
        int pts = (int) (ms / 30_000);
        if (pts > 0) award(p, pts, Tr.t("hideandseek.msg.hid_for_s", (ms / 1000)));
    }

    private double nearestSeekerDist(double[] at) {
        double best = 1e9;
        for (PlayerEntry q : st().players) {
            if (q.role != Role.SEEKER) continue;
            double[] o = predicted(q.id);
            if (o != null) best = Math.min(best, Math.sqrt(Math.pow(at[0] - o[0], 2) + Math.pow(at[1] - o[1], 2) + Math.pow(at[2] - o[2], 2)));
        }
        return best;
    }

    /** A new seeker gets a full set of tag balls. */
    private void giveBalls(PlayerEntry p) {
        int ammo = st().settings.ballAmmo;
        p.balls = ammo > 0 ? ammo : -1;
        p.ballNext = 0;
    }

    private void rechargeBalls(GameState st, long now) {
        int ammo = st.settings.ballAmmo;
        for (PlayerEntry p : st.players) {
            if (p.ballNext <= 0 || now < p.ballNext) continue;
            if (ammo > 0 && p.balls >= 0 && p.balls < ammo) p.balls++;
            p.ballNext = ammo > 0 && p.balls >= 0 && p.balls < ammo ? now + st.settings.ballRecharge * 1000L : 0;
            dirty = true;
        }
    }

    /** Where this player probably is now: last report plus velocity for up to 1.5 s. */
    private double[] predicted(UUID id) {
        double[] p = lastPos.get(id);
        if (p == null) return null;
        double[] v = vel.get(id);
        if (v == null) return p;
        double dt = Math.min(1500, age(id));
        return new double[]{p[0] + v[0] * dt, p[1] + v[1] * dt, p[2] + v[2] * dt};
    }

    private long age(UUID id) {
        Long at = posAt.get(id);
        return at == null ? 2000 : Math.max(0, now() - at);
    }

    private boolean everyoneInArea(long now) {
        boolean any = false;
        for (PlayerEntry p : st().players) {
            if (!p.hasMod || p.role == Role.SPECTATOR) continue;
            Long at = inZoneAt.get(p.id);
            if (at == null || now - at > 2500) return false;
            any = true;
        }
        return any;
    }

    private boolean everyoneVoted() {
        GameState st = st();
        for (PlayerEntry p : st.players) {
            if (!p.hasMod || p.role == Role.SPECTATOR) continue;
            if (!st.votes.containsKey(p.id.toString())) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ game modes

    /** Is the seek phase over because nobody is left to find? */
    boolean roundOver() {
        GameState st = st();
        return switch (st.settings.mode) {
            case TEAMS -> teamAlive(1) == 0 || teamAlive(2) == 0;
            case SARDINES -> st.seekerCount() <= 1;
            case HOT_POTATO -> false; // only time ends it
            default -> st.hidersLeft() == 0;
        };
    }

    private int teamAlive(int team) {
        int n = 0;
        for (PlayerEntry p : st().players) if (p.team == team && !p.found && p.role != Role.SPECTATOR) n++;
        return n;
    }

    private int teamPoints(int team) {
        int n = 0;
        for (PlayerEntry p : st().players) if (p.team == team) n += p.points;
        return n;
    }

    private String teamNames(int team) {
        List<String> n = new ArrayList<>();
        for (PlayerEntry p : st().players) if (p.team == team) n.add(p.name);
        return Tr.t(team == 1 ? "hideandseek.msg.team_red" : "hideandseek.msg.team_blue", String.join(", ", n));
    }

    /** A valid tag: what it does depends on the game mode. */
    private void onTag(PlayerEntry finder, PlayerEntry target, String by) {
        GameState st = st();
        long now = now();
        switch (st.settings.mode) {
            case SARDINES -> {
                // the finder squeezes in with the sardines
                finder.role = Role.HIDER;
                finder.balls = -1;
                dirty = true;
                award(finder, 5, Tr.t("hideandseek.msg.found_the_sardines"));
                PlayerEntry sardine = st.player(st.seeker);
                if (sardine != null && sardine != finder) award(sardine, 2, Tr.t("hideandseek.msg.joined_you", finder.name));
                toast(Tr.t("hideandseek.msg.found_the_sardines_and_joins", finder.name, (st.seekerCount())), 0xFFFFD54F);
                if (roundOver()) endRound(true);
            }
            case HOT_POTATO -> {
                if (target.has("immune", now)) return; // just handed it over: no instant tag-back
                finder.role = Role.HIDER;
                finder.fx.put("immune", now + 5000);
                finder.balls = -1;
                target.role = Role.SEEKER;
                giveBalls(target);
                st.seekerIds.remove(finder.id);
                st.seekerIds.add(target.id);
                st.seeker = target.id;
                dirty = true;
                award(finder, 3, Tr.t("hideandseek.msg.passed_the_potato_to", target.name));
                toast(Tr.t("hideandseek.msg.tagged_is_it", finder.name, target.name, target.name), 0xFFFFD54F);
            }
            default -> markFound(target, by, finder);
        }
    }

    private void markFound(PlayerEntry p, String by, PlayerEntry finder) {
        GameState st = st();
        if (p.found) return;
        p.found = true;
        boolean infected = st.infection() && st.phase == Phase.SEEK;
        if (infected) {
            p.role = Role.SEEKER;
            giveBalls(p);
        }
        dirty = true;
        if (p.id.equals(st.bounty)) st.bounty = null;
        if (st.phase == Phase.SEEK) {
            foundAt.put(p.id, now());
            survivalPoints(p);
            if (finder != null && finder != p) {
                finder.stats.finds++;
                boolean bounty = p.id.equals(st.bounty);
                award(finder, bounty ? 10 : 5, Tr.t(bounty ? "hideandseek.msg.found_bounty" : "hideandseek.msg.found_x", p.name));
            }
        }
        LOG.info("{} found by {} (mode {}, now {}), hiders left {}",
                p.name, by, st.settings.mode, p.role, st.hidersLeft());
        s.broadcast(Msg.FOUND, Map.of("name", p.name, "id", p.id.toString(), "infected", infected), null);
        toast(Tr.t(infected ? "hideandseek.msg.caught_by" : "hideandseek.msg.found_by", p.name, by, st.hidersLeft()), 0xFFFFD54F);
        if (st.phase == Phase.SEEK && roundOver()) endRound(true);
    }

    private void forcedTaunts() {
        GameState st = st();
        for (PlayerEntry p : st.players) {
            if (p.role != Role.HIDER || p.found) continue;
            double[] pos = lastPos.get(p.id);
            if (pos == null) continue;
            s.broadcast(Msg.TAUNT, tauntBody(p, rnd.nextInt(Taunts.COUNT), pos, true), null);
        }
    }

    /** A taunt for everyone: who, which sound, where, and their disguise (for the Prop sound taunt). */
    private Map<String, Object> tauntBody(PlayerEntry p, int idx, double[] at, boolean forced) {
        Map<String, Object> b = new HashMap<>();
        b.put("name", p.name);
        b.put("s", idx);
        b.put("x", at[0]);
        b.put("y", at[1]);
        b.put("z", at[2]);
        if (forced) b.put("forced", true);
        if (p.disguise != null && st().settings.props) b.put("d", p.disguise);
        return b;
    }

    // ------------------------------------------------------------------ hiding spots

    private void recordSpots() {
        clearSpots();
        for (PlayerEntry p : st().players) {
            double[] pos = lastPos.get(p.id);
            if (p.role == Role.HIDER && !p.found && pos != null) setSpot(p, pos);
        }
    }

    /** Records a hider's spot and tells them, so their HUD warning and our report agree. */
    private void setSpot(PlayerEntry p, double[] pos) {
        spots.put(p.id, pos.clone());
        s.sendPrivate(Msg.SPOT, Map.of("x", pos[0], "y", pos[1], "z", pos[2], "round", st().round), p.id);
    }

    private void clearSpots() {
        spots.clear();
        strayed.clear();
    }

    /** Seek phase: tell everyone once when a hider wanders more than the set distance from where they hid. */
    private void checkSpot(PlayerEntry p, double[] pos) {
        GameState st = st();
        int radius = st.settings.spotRadius;
        if (p == null || radius <= 0 || st.phase != Phase.SEEK || p.role != Role.HIDER || p.found) return;
        if (!spots.containsKey(p.id)) setSpot(p, pos); // no position at seek start: start from here
        double[] spot = spots.get(p.id);
        double d = Math.sqrt(Math.pow(pos[0] - spot[0], 2) + Math.pow(pos[1] - spot[1], 2) + Math.pow(pos[2] - spot[2], 2));
        if (d > radius && strayed.add(p.id)) {
            toast(Tr.t("hideandseek.msg.moved_more_than_blocks_from", p.name, radius), 0xFFFFAB40);
        } else if (d < radius * 0.7) {
            strayed.remove(p.id); // back near the spot: report again next time
        }
    }

    // ------------------------------------------------------------------ connection

    /** Players whose client went silent (crash, lost internet) are marked as gone, and everyone is told. */
    private void checkLostPlayers(long now) {
        GameState st = st();
        for (PlayerEntry p : st.players) {
            if (!p.hasMod || p.id.equals(st.hostId)) continue;
            Long seen = lastSeen.putIfAbsent(p.id, now); // first look (e.g. right after a host handover): start counting
            if (seen == null || now - seen <= LOST_MS) continue;
            p.hasMod = false;
            dirty = true;
            system(Tr.t("hideandseek.msg.lost_connection", p.name));
        }
    }

    /** A grey line in everyone's chat (join/leave). */
    private void system(String text) {
        s.broadcast(Msg.CHAT_MSG, Map.of("text", text, "sys", true), null);
    }

    private void toast(String text, int color) {
        s.broadcast(Msg.TOAST, Map.of("text", text, "color", color), null);
    }
}
