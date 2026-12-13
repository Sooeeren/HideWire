package com.hideandseek.net;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.hideandseek.HideAndSeekClient;
import com.hideandseek.HnsConfig;
import com.hideandseek.game.*;
import com.hideandseek.map.MapShare;
import com.hideandseek.ui.Hud;
import net.minecraft.client.MinecraftClient;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * One hide-and-seek room. Either the host (runs the game) or a client (mirrors the host's state).
 * If the host leaves or goes silent, the next player in line takes over the room (host handover).
 */
public final class Session {
    public static final Gson GSON = new GsonBuilder().create();
    /** How long the host may be silent before the first successor takes over. */
    private static final long TAKEOVER_MS = 15000;
    /** Extra wait per place in the successor line, so only one player takes over. */
    private static final long TAKEOVER_STEP_MS = 8000;
    private static Session current;

    public final String code;
    public boolean isHost;
    public final UUID selfId;
    public final String selfName;
    public GameState state = new GameState();
    public HostLogic host;
    public int stateVersion;
    public volatile boolean connected;
    public volatile String status = "Starting...";

    private final Crypto crypto;
    private final MqttTransport transport;
    private final Queue<Envelope> inbox = new ConcurrentLinkedQueue<>();
    private boolean gotSnapshot;
    private boolean wasConnected;
    private boolean needRejoin;
    private long lastJoin, lastPing, lastHostSeen;
    private int pings;
    private long clockOffset;
    private long bestRtt = Long.MAX_VALUE;

    public static Session get() {
        return current;
    }

    public static void startHost() {
        startHost(Crypto.newRoomCode());
    }

    public static void startHost(String code) {
        leaveCurrent();
        current = new Session(Crypto.normalizeCode(code), true);
    }

    public static void join(String code) {
        leaveCurrent();
        current = new Session(Crypto.normalizeCode(code), false);
        HnsConfig.get().lastRoom = current.code;
        HnsConfig.save();
    }

    public static void leaveCurrent() {
        if (current != null) current.leave();
    }

    private Session(String code, boolean isHost) {
        this.code = code;
        this.isHost = isHost;
        MinecraftClient mc = MinecraftClient.getInstance();
        this.selfName = mc.getSession().getUsername();
        UUID id = com.hideandseek.compat.Compat.sessionUuid(mc);
        this.selfId = id != null ? id : UUID.nameUUIDFromBytes(("OfflinePlayer:" + selfName).getBytes(StandardCharsets.UTF_8));
        this.crypto = new Crypto(code);
        HideAndSeekClient.LOG.info("Hide & Seek room {} as {} ({}) {}", code, selfName, selfId, isHost ? "[host]" : "[client]");
        ClientEvents.reset();
        ClientGame.reset();
        MapShare.reset();
        WheelArt.reset();
        this.transport = new MqttTransport(HnsConfig.get().broker, Crypto.topicFor(code), this::onRaw, this::onStatus);
        if (isHost) {
            host = new HostLogic(this);
            gotSnapshot = true;
        }
        transport.connect();
        lastHostSeen = System.currentTimeMillis();
    }

    private void onStatus(boolean c, String text) {
        connected = c;
        status = text;
    }

    private void onRaw(byte[] payload) {
        byte[] plain = crypto.decrypt(payload);
        if (plain == null) return;
        try {
            Envelope e = GSON.fromJson(new String(plain, StandardCharsets.UTF_8), Envelope.class);
            if (e != null && e.t != null && e.f != null) inbox.add(e);
        } catch (Exception ex) {
            HideAndSeekClient.LOG.debug("Bad message: {}", ex.getMessage());
        }
    }

    private Envelope make(String type, Object body, UUID to) {
        Envelope e = new Envelope();
        e.t = type;
        e.f = selfId;
        e.n = selfName;
        e.to = to == null ? null : to.toString();
        e.ts = System.currentTimeMillis();
        e.b = body == null ? new JsonObject() : GSON.toJsonTree(body);
        return e;
    }

    private void publish(Envelope e) {
        transport.publish(crypto.encrypt(GSON.toJson(e).getBytes(StandardCharsets.UTF_8)));
    }

    /** Client -> host. On the host itself the request is handled directly. */
    public void request(String type, Object body) {
        Envelope e = make(type, body, null);
        if (isHost) host.handle(e);
        else publish(e);
    }

    /** Host -> everyone (or one player). Applied locally too when it concerns the host. */
    public void broadcast(String type, Object body, UUID to) {
        Envelope e = make(type, body, to);
        publish(e);
        if (to == null || to.equals(selfId)) ClientEvents.handle(this, e);
    }

    public void tick(MinecraftClient mc) {
        Envelope e;
        while ((e = inbox.poll()) != null) dispatch(e);

        long now = System.currentTimeMillis();
        boolean c = connected;
        if (c && !wasConnected) lastHostSeen = now; // our own connection was down; don't blame the host
        wasConnected = c;
        if (isHost) {
            host.tick();
        } else if (connected) {
            if ((!gotSnapshot || needRejoin) && now - lastJoin > (needRejoin ? 3000 : 2000)) {
                lastJoin = now;
                request(Msg.JOIN, Map.of("mod", true));
            }
            if (now - lastPing > (pings < 5 ? 1500 : 15000)) {
                lastPing = now;
                pings++;
                request(Msg.PING, Map.of("t0", now));
            }
            if (gotSnapshot) {
                long silent = now - lastHostSeen;
                int rank = successorRank();
                if (rank >= 0 && silent > TAKEOVER_MS + rank * TAKEOVER_STEP_MS) {
                    promote("the host stopped responding");
                } else if (silent > 12000 && !status.startsWith("Host")) {
                    status = "Host not responding...";
                }
            }
        }
        MapShare.tick(this);
        WheelArt.tick(this);
        ClientGame.tick(mc, this);
    }

    /** Is (epoch, id) a newer host than (curEpoch, curId)? Ties go to the smaller id, so two hosts never fight. */
    private static boolean outranks(int epoch, UUID id, int curEpoch, UUID curId) {
        if (epoch != curEpoch) return epoch > curEpoch;
        return curId == null || id.toString().compareTo(curId.toString()) < 0;
    }

    private void dispatch(Envelope e) {
        if (selfId.equals(e.f)) return; // our own echo from the relay
        if (e.to != null && !e.to.equals(selfId.toString())) return;
        if (Msg.isRequest(e.t)) {
            if (isHost) host.handle(e);
            return;
        }
        boolean fromOtherHost = state.hostId == null || !state.hostId.equals(e.f);
        if (fromOtherHost) {
            // Only a snapshot from a newer host may replace the current host.
            if (!Msg.SNAPSHOT.equals(e.t)) {
                if (isHost || gotSnapshot) return;
            } else {
                int epoch = e.i("epoch", 0);
                if (isHost) {
                    if (!outranks(epoch, e.f, state.epoch, selfId)) return;
                    demote();
                } else if (gotSnapshot && !outranks(epoch, e.f, state.epoch, state.hostId)) {
                    return;
                }
            }
        } else if (isHost) {
            return;
        }
        lastHostSeen = System.currentTimeMillis();
        if (status.startsWith("Host")) status = "Connected";
        ClientEvents.handle(this, e);
    }

    /** Called by ClientEvents when a snapshot from the host replaced our state. */
    public void onSnapshot(GameState ns) {
        UUID oldHost = state.hostId;
        state = ns;
        gotSnapshot = true;
        if (ns.player(selfId) != null) needRejoin = false;
        else if (oldHost != null && !oldHost.equals(ns.hostId)) needRejoin = true;
        if (oldHost != null && !oldHost.equals(ns.hostId)) {
            resetClock();
            Hud.toast(ns.hostName + " is now the host.", 0xFF81C784);
        }
    }

    /** The first players with the mod (in join order) are next in line to host. -1 = not in line. */
    private int successorRank() {
        int rank = 0;
        for (PlayerEntry p : state.players) {
            if (p.id.equals(state.hostId) || !p.hasMod) continue;
            if (p.id.equals(selfId)) return rank;
            rank++;
        }
        return -1;
    }

    private UUID firstSuccessor() {
        for (PlayerEntry p : state.players) {
            if (!p.id.equals(state.hostId) && p.hasMod) return p.id;
        }
        return null;
    }

    /** Take over the room using the last state we got from the old host. */
    public void promote(String reason) {
        if (isHost) return;
        GameState st = state;
        // Timers are in the old host's clock; convert them to ours.
        long off = clockOffset;
        st.phaseStart -= off;
        if (st.phaseEnd > 0) st.phaseEnd -= off;
        if (st.spin != null) st.spin.startAt -= off;
        UUID oldHost = st.hostId;
        isHost = true;
        clockOffset = 0;
        gotSnapshot = true;
        host = HostLogic.adopt(this, oldHost);
        status = "Connected";
        Hud.toast("You are now the host (" + reason + ").", 0xFF81C784);
        HideAndSeekClient.LOG.info("Took over room {} as host: {}", code, reason);
    }

    /** Another (newer) host exists: become a normal client again. */
    private void demote() {
        isHost = false;
        host = null;
        needRejoin = true;
        lastJoin = 0;
        resetClock();
        Hud.toast("Another player took over as host.", 0xFFFFAA00);
    }

    private void resetClock() {
        bestRtt = Long.MAX_VALUE;
        pings = 0;
        lastPing = 0;
    }

    public void onPong(Envelope e) {
        long now = System.currentTimeMillis();
        long t0 = e.l("t0");
        long h = e.l("h");
        long rtt = now - t0;
        if (rtt < 0 || rtt > 10000) return;
        if (rtt <= bestRtt * 1.5) {
            bestRtt = Math.min(bestRtt, rtt);
            clockOffset = h - (t0 + now) / 2;
        }
    }

    /** Called when the old host announced it is leaving. */
    public void onHostLeft(Envelope e) {
        String next = e.s("next");
        if (next == null) {
            Hud.toast("The host closed the room.", 0xFFFF5555);
            leave();
        } else if (next.equals(selfId.toString())) {
            promote(state.hostName + " left");
        } else {
            lastHostSeen = System.currentTimeMillis();
            Hud.toast("The host left: handing the room over...", 0xFFFFAA00);
        }
    }

    /** Current time on the host's clock, used for all phase timers. */
    public long hostNow() {
        return System.currentTimeMillis() + clockOffset;
    }

    public boolean hasSnapshot() {
        return gotSnapshot;
    }

    public void sendRaw(String type, Object body) {
        publish(make(type, body, null));
    }

    public void leave() {
        try {
            if (isHost) {
                UUID next = firstSuccessor();
                // Our own players list and state stay with the successor; it has the last snapshot.
                publish(make(Msg.HOST_LEFT, next == null ? Map.of() : Map.of("next", next.toString()), null));
            } else {
                request(Msg.LEAVE, null);
            }
        } catch (Exception ignored) {
        }
        transport.close();
        if (current == this) current = null;
        ClientGame.reset();
        MapShare.reset();
        Hud.clearReveal();
    }
}
