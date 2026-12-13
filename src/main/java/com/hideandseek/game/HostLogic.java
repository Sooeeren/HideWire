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
    private final Session s;
    private final Random rnd = new SecureRandom();
    private final Map<UUID, Long> lastTaunt = new HashMap<>();
    private final Map<UUID, double[]> lastPos = new HashMap<>();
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
    /** Clients ping at least every 15 s (and send their position every second in a round). */
    private static final long LOST_MS = 45000;
    private long lastForced;
    private long lastSnapshot;
    private long lastTileIndex;
    private boolean dirty = true;
    private final MapShare.Sender tileSender = new MapShare.Sender();

    private HostLogic(Session s, boolean adopted) {
        this.s = s;
    }

    /**
     * Host handover: continue an existing room from the last snapshot.
     * The old host is removed; if it was the seeker mid-round, the round is stopped.
     */
    public static HostLogic adopt(Session s, UUID oldHost) {
        HostLogic h = new HostLogic(s, true);
        GameState st = s.state;
        String oldName = st.nameOf(oldHost);
        st.epoch++;
        st.hostId = s.selfId;
        st.hostName = s.selfName;
        PlayerEntry old = st.player(oldHost);
        if (old != null) st.players.remove(old);
        PlayerEntry me = st.player(s.selfId);
        if (me != null) me.hasMod = true;
        h.lastForced = now();
        boolean midRound = st.phase != Phase.LOBBY && st.phase != Phase.REVEAL;
        boolean noSeekerLeft = st.phase == Phase.SPIN ? oldHost != null && oldHost.equals(st.pendingSeeker) : st.seekerCount() == 0;
        if (midRound && noSeekerLeft) {
            h.toLobby();
            st.result = "The seeker (" + oldName + ") left. Round stopped.";
        } else if (st.phase == Phase.SEEK && st.hidersLeft() == 0) {
            h.endRound(true);
        }
        // Snapshot first so everyone accepts us as the new host, then tell them.
        h.dirty = false;
        h.lastSnapshot = now();
        s.broadcast(Msg.SNAPSHOT, st, null);
        h.toast(s.selfName + " is now the host (" + oldName + " left).", 0xFF81C784);
        h.system(oldName + " left the room. " + s.selfName + " is now the host.");
        h.lastTileIndex = now() - 110000; // re-announce the map soon
        return h;
    }

    public HostLogic(Session s) {
        this.s = s;
        GameState st = s.state;
        st.hostId = s.selfId;
        st.hostName = s.selfName;
        st.players.add(new PlayerEntry(s.selfId, s.selfName, true));
        WheelArt.restore(st.settings);
        MapPack p = com.hideandseek.map.PackManager.getActive();
        if (p != null) setPack(p);
    }

    private GameState st() {
        return s.state;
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
        if (now - lastSeenScan > 5000) {
            lastSeenScan = now;
            checkLostPlayers(now);
        }
        // Travel phase ends early once everyone with the mod is inside the area.
        if (st.phase == Phase.GATHER && now - st.phaseStart > 3000 && everyoneInArea(now)) {
            toast("Everyone is in the area!", 0xFF81C784);
            startHiding();
        }
        if (dirty || now - lastSnapshot > 5000) {
            dirty = false;
            lastSnapshot = now;
            s.broadcast(Msg.SNAPSHOT, st, null);
        }
        if (now - lastTileIndex > 120000) sendTileIndex(null);
        tileSender.tick(s, st.packName);
    }

    private long lastStageScan;

    /** Seek-phase events: announce each new stage, keep hider halves and (stage 4) positions up to date. */
    private void seekStages(GameState st, long now) {
        int stage = SeekStages.stageAt(st, now);
        if (stage != st.seekStage) {
            int old = st.seekStage;
            st.seekStage = stage;
            dirty = true;
            if (stage > old) toast(switch (stage) {
                case SeekStages.SPLIT -> "\u2702 The area is split in half! Seekers can see which half each hider is in.";
                case SeekStages.THIRD_PERSON -> "\uD83D\uDCF7 Hiders: send a THIRD PERSON screenshot now!";
                case SeekStages.FIRST_PERSON -> "\uD83D\uDCF7 Hiders: send a FIRST PERSON screenshot now!";
                default -> "\u26A0 Distances to everyone are shown. No sneaking: sneakers glow!";
            }, 0xFFFFD54F);
        }
        if (now - lastStageScan < 1000) return;
        lastStageScan = now;
        Zone z = st.zone();
        for (PlayerEntry p : st.players) {
            double[] pos = lastPos.get(p.id);
            int half = stage >= SeekStages.SPLIT && z != null && pos != null && z.points.size() >= 3
                    && p.role == Role.HIDER && !p.found ? z.halfOf(pos[0], pos[2]) : 0;
            if (half != p.half) {
                p.half = half;
                dirty = true;
            }
            double[] share = stage >= SeekStages.NO_SNEAK && pos != null && p.role != Role.SPECTATOR ? pos.clone() : null;
            // seekers on the map: whole blocks are plenty, and keep the snapshot from changing on every small step
            if (share == null && pos != null && st.settings.seekersOnMap && p.role == Role.SEEKER
                    && (st.phase == Phase.HIDE || st.phase == Phase.SEEK)) {
                share = new double[]{Math.round(pos[0]), Math.round(pos[1]), Math.round(pos[2])};
            }
            if (!java.util.Arrays.equals(share, p.pos)) {
                p.pos = share;
                dirty = true;
            }
        }
    }

    /** Tells clients which map tiles exist, so they can download what they are missing. */
    public void sendTileIndex(UUID to) {
        lastTileIndex = now();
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
                st.stageMs = SeekStages.intervalMs();
                st.seekStage = 0;
                lastForced = now();
                recordSpots();
                toast("The seeker has been released!", 0xFFEF5350);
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
            Hud.toast("Your map pack has no zones. Create some in the map editor first.", 0xFFFF5555);
            return;
        }
        List<PlayerEntry> pool = participants();
        if (pool.size() < 2) {
            Hud.toast("You need at least 2 players.", 0xFFFF5555);
            return;
        }
        for (PlayerEntry p : st.players) {
            p.found = false;
            p.outside = false;
            p.role = pool.contains(p) ? Role.HIDER : Role.SPECTATOR;
        }
        // Weighted lottery: the wheel slices are sized by each player's chance.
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
        st.spin = SpinInfo.create("seeker", labels, weights, winner, now() + 800, 6500, rnd);
        st.pendingSeeker = chosen.id;
        st.seeker = null;
        st.hidersAtStart = 0;
        st.zoneId = -1;
        st.votes.clear();
        st.result = null;
        st.round++;
        lastTaunt.clear();
        lastThrow.clear();
        clearSpots();
        setPhaseUntil(Phase.SPIN, st.spin.endAt() + 2500);
    }

    private void afterSeekerSpin() {
        GameState st = st();
        com.hideandseek.HideAndSeekClient.LOG.info("Seeker chosen: {}", st.nameOf(st.pendingSeeker));
        st.seeker = st.pendingSeeker;
        st.lastSeeker = st.seeker;
        PlayerEntry seeker = st.player(st.seeker);
        if (seeker != null) seeker.role = Role.SEEKER;
        // fair odds: everyone who wasn't picked gets an extra ticket, the seeker starts over
        for (PlayerEntry p : participants()) p.tickets = p == seeker ? 1 : Math.min(p.tickets + 1, 20);
        st.hidersAtStart = 0;
        st.hidersAtStart = st.hidersTotal();
        toast(st.nameOf(st.seeker) + " is the seeker!", 0xFFFFD54F);
        startPick();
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
        toast("Area: " + z.label(), 0xFF4FC3F7);
        inZoneAt.clear();
        if (st.settings.gather) setPhase(Phase.GATHER, st.settings.travelSeconds * 1000L);
        else startHiding();
    }

    public void startHiding() {
        GameState st = st();
        if (st.zone() == null || st.phase == Phase.HIDE || st.phase == Phase.SEEK) return;
        setPhase(Phase.HIDE, st.settings.hideSeconds * 1000L);
        toast("Hide! " + st.settings.hideSeconds + " seconds.", 0xFF66BB6A);
    }

    private void endRound(boolean seekerWon) {
        GameState st = st();
        if (seekerWon) {
            st.result = st.infection() ? "Everyone got infected! Seekers win." : st.nameOf(st.seeker) + " found everyone!";
        } else {
            List<String> left = new ArrayList<>();
            for (PlayerEntry p : st.players) if (p.role == Role.HIDER && !p.found) left.add(p.name);
            st.result = (st.infection() ? "Survivors win! Never infected: " : "Hiders win! Never found: ") + String.join(", ", left);
        }
        setPhase(Phase.REVEAL, 15000);
        com.hideandseek.HideAndSeekClient.LOG.info("Round over [{}]: {}", st.settings.mode, st.result);
    }

    private void toLobby() {
        GameState st = st();
        st.spin = null;
        st.votes.clear();
        st.seeker = null;
        st.pendingSeeker = null;
        st.hidersAtStart = 0;
        for (PlayerEntry p : st.players) {
            p.outside = false;
            p.found = false;
            if (p.role == Role.SEEKER) p.role = Role.HIDER;
        }
        clearSpots();
        setPhase(Phase.LOBBY, 0);
    }

    public void stopRound() {
        toLobby();
        toast("The host stopped the round.", 0xFFAAAAAA);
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
            markFound(p, "the host");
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
        if (p != null) {
            lastSeen.put(from, now());
            // a player we thought was gone is talking to us again
            if (!p.hasMod && !Msg.JOIN.equals(e.t) && !Msg.LEAVE.equals(e.t)) {
                p.hasMod = true;
                dirty = true;
                system(p.name + " reconnected.");
            }
        }
        switch (e.t) {
            case Msg.JOIN -> {
                // Clients resend JOIN until they get a snapshot (and after a host handover): announce only real joins.
                boolean wasHere = p != null && p.hasMod;
                if (p == null) {
                    PlayerEntry byName = st.playerByName(e.n);
                    if (byName != null && !byName.hasMod) {
                        byName.id = from;
                        p = byName;
                    } else {
                        p = new PlayerEntry(from, e.n, true);
                        p.role = st.phase == Phase.LOBBY ? Role.HIDER : Role.SPECTATOR;
                        st.players.add(p);
                    }
                }
                if (!wasHere) {
                    system(e.n + " joined the room." + (p.role == Role.SPECTATOR ? " (watching until the next round)" : ""));
                }
                lastSeen.put(from, now());
                p.hasMod = true;
                p.name = e.n;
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
                system(p.name + " left the room.");
                dirty = true;
            }
            case Msg.WHEEL_REQ -> {
                if (p != null) WheelArt.onRequest(s, e.l("crc"));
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
                lastPos.put(from, new double[]{e.d("x"), e.d("y"), e.d("z")});
                checkSpot(p, lastPos.get(from));
                if (e.bool("in") && st.zone() != null) inZoneAt.put(from, now());
                else inZoneAt.remove(from);
            }
            case Msg.FLYING -> {
                if (p == null) return;
                Long last = lastFlyToast.get(from);
                if (last != null && now() - last < 15000) return;
                lastFlyToast.put(from, now());
                toast("\u26A0 " + p.name + " tried to fly (blocked)", 0xFFFF5555);
            }
            case Msg.FREECAM -> {
                if (p == null) return;
                Long last = lastCamToast.get(from);
                if (last != null && now() - last < 15000) return;
                lastCamToast.put(from, now());
                toast("\u26A0 " + p.name + " tried to use freecam (blocked)", 0xFFFF5555);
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
                toast("\u26A0 " + p.name + " left the area!", 0xFFFF5555);
                if (p.role != Role.HIDER) return;
                switch (st.settings.outPenalty) {
                    case REVEAL -> s.broadcast(Msg.REVEAL_POS,
                            Map.of("name", p.name, "x", e.d("x"), "y", e.d("y"), "z", e.d("z")), null);
                    case FOUND -> {
                        if (st.phase == Phase.SEEK) markFound(p, "leaving the area");
                    }
                    default -> { }
                }
            }
            case Msg.BACK_IN -> {
                if (p == null || !p.outside) return;
                p.outside = false;
                dirty = true;
                toast(p.name + " is back in the area", 0xFFAAAAAA);
            }
            case Msg.TAUNT_REQ -> {
                if (p == null || p.role != Role.HIDER || p.found || st.phase != Phase.SEEK) return;
                long now = now();
                Long last = lastTaunt.get(from);
                if (last != null && now - last < 1000) return; // no cooldown, just no spamming the relay
                lastTaunt.put(from, now);
                s.broadcast(Msg.TAUNT, Map.of("name", p.name, "s", e.i("s", 0),
                        "x", e.d("x"), "y", e.d("y"), "z", e.d("z")), null);
            }
            case Msg.THROW -> {
                if (st.phase != Phase.SEEK || !st.isSeeker(from) || !st.settings.tagBall) return;
                long now = now();
                Long last = lastThrow.get(from);
                if (last != null && now - last < TagBall.COOLDOWN_MS - 300) return;
                lastThrow.put(from, now);
                s.broadcast(Msg.THROWN, Map.of("by", from.toString(), "x", e.d("x"), "y", e.d("y"), "z", e.d("z"),
                        "vx", e.d("vx"), "vy", e.d("vy"), "vz", e.d("vz")), null);
            }
            case Msg.FOUND_CLAIM -> {
                if (st.phase != Phase.SEEK || !st.isSeeker(from)) return;
                String id = e.s("id");
                PlayerEntry target = null;
                try {
                    if (id != null) target = st.player(UUID.fromString(id));
                } catch (IllegalArgumentException ignored) {
                }
                if (target == null) target = st.playerByName(e.s("name"));
                if (target == null || target.role != Role.HIDER) return;
                String via = e.s("via");
                if ("ball".equals(via) && !st.settings.tagBall) return;
                // Positions arrive once a second, so allow some slack on top of the real limit.
                double max = "ball".equals(via) ? 80 : "menu".equals(via) ? 15 + 8 : 6 + 8;
                double[] a = lastPos.get(from), b = lastPos.get(target.id);
                if (a != null && b != null && Math.hypot(Math.hypot(a[0] - b[0], a[1] - b[1]), a[2] - b[2]) > max) return;
                String by = st.nameOf(from);
                if ("ball".equals(via)) by += " (tag ball, " + e.i("dist", 0) + "m)";
                else if ("menu".equals(via)) by += " (menu)";
                markFound(target, by);
            }
            case Msg.SELF_FOUND -> {
                if (p != null && st.phase == Phase.SEEK && p.role == Role.HIDER) markFound(p, "themselves");
            }
            default -> { }
        }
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

    private void markFound(PlayerEntry p, String by) {
        GameState st = st();
        if (p.found) return;
        p.found = true;
        boolean infected = st.infection() && st.phase == Phase.SEEK;
        if (infected) p.role = Role.SEEKER;
        dirty = true;
        com.hideandseek.HideAndSeekClient.LOG.info("{} found by {} (mode {}, now {}), hiders left {}",
                p.name, by, st.settings.mode, p.role, st.hidersLeft());
        s.broadcast(Msg.FOUND, Map.of("name", p.name, "id", p.id.toString(), "infected", infected), null);
        toast(infected
                ? "\u2623 " + p.name + " was caught by " + by + " and is now a seeker! (" + st.hidersLeft() + " left)"
                : p.name + " was found by " + by + "! (" + st.hidersLeft() + " left)", 0xFFFFD54F);
        if (st.phase == Phase.SEEK && st.hidersLeft() == 0) endRound(true);
    }

    private void forcedTaunts() {
        GameState st = st();
        for (PlayerEntry p : st.players) {
            if (p.role != Role.HIDER || p.found) continue;
            double[] pos = lastPos.get(p.id);
            if (pos == null) continue;
            s.broadcast(Msg.TAUNT, Map.of("name", p.name, "s", rnd.nextInt(Taunts.COUNT),
                    "x", pos[0], "y", pos[1], "z", pos[2], "forced", true), null);
        }
    }

    // ------------------------------------------------------------------ hiding spots

    private void recordSpots() {
        clearSpots();
        for (PlayerEntry p : st().players) {
            double[] pos = lastPos.get(p.id);
            if (p.role == Role.HIDER && !p.found && pos != null) spots.put(p.id, pos.clone());
        }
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
        double[] spot = spots.computeIfAbsent(p.id, k -> pos.clone()); // no position at seek start: start from here
        double d = Math.sqrt(Math.pow(pos[0] - spot[0], 2) + Math.pow(pos[1] - spot[1], 2) + Math.pow(pos[2] - spot[2], 2));
        if (d > radius && strayed.add(p.id)) {
            toast("\u26A0 " + p.name + " moved more than " + radius + " blocks from their hiding spot!", 0xFFFFAB40);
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
            system(p.name + " lost connection.");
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
