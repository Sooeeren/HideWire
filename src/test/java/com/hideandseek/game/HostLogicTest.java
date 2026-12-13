package com.hideandseek.game;

import com.google.gson.Gson;
import com.hideandseek.map.Zone;
import com.hideandseek.net.Envelope;
import com.hideandseek.net.Msg;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/** The host's round flow, driven through a fake room: joins, the wheel, phases, tags and the modes. */
class HostLogicTest {
    private static final Gson GSON = new Gson();

    /** A room that records what the host sends. */
    static final class FakeLink implements HostLink {
        final GameState state = new GameState();
        final UUID self = UUID.randomUUID();
        final List<String> sent = new ArrayList<>();
        final List<String> local = new ArrayList<>();
        public GameState state() { return state; }
        public UUID selfId() { return self; }
        public String selfName() { return "Host"; }
        public String code() { return "TEST-0000"; }
        public void broadcast(String type, Object body, UUID to) { sent.add(type); }
        public void sendPrivate(String type, Object body, UUID to) { sent.add(type + ">" + to); }
        public void localToast(String text, int color) { local.add(text); }
        public String publicKey() { return "host-key"; }
        public String dhPublicKey() { return "host-dh"; }
        public String modVersion() { return "test"; }
    }

    private FakeLink link;
    private HostLogic host;
    private final Map<String, UUID> ids = new HashMap<>();

    private Envelope env(String type, String name, Object body) {
        Envelope e = new Envelope();
        e.t = type;
        e.f = name.equals("Host") ? link.self : ids.computeIfAbsent(name, k -> UUID.randomUUID());
        e.n = name;
        e.k = "key-" + name;
        e.d = "dh-" + name;
        e.ts = System.currentTimeMillis();
        e.b = GSON.toJsonTree(body == null ? Map.of() : body);
        return e;
    }

    private void join(String name) {
        host.handle(env(Msg.JOIN, name, Map.of("mod", true, "ver", "test")));
    }

    private void pos(String name, double x, double z) {
        host.handle(env(Msg.POS, name, Map.of("x", x, "y", 64.0, "z", z, "in", true)));
    }

    private PlayerEntry p(String name) {
        return link.state.playerByName(name);
    }

    /** Runs the host until the current phase's timer has run out. */
    private void finishPhase() {
        link.state.phaseEnd = 1;
        host.tick();
    }

    @BeforeEach
    void setUp() {
        link = new FakeLink();
        host = new HostLogic(link);
        Zone z = new Zone();
        z.id = 1;
        z.name = "Test";
        z.points = new ArrayList<>(List.of(new int[]{0, 0}, new int[]{100, 0}, new int[]{100, 100}, new int[]{0, 100}));
        link.state.zones.add(z);
        Settings c = link.state.settings;
        c.pickMode = Settings.PickMode.RANDOM;
        c.gather = false;
        c.readyCheck = false;
        c.hostPlays = false;
        join("Alex");
        join("Sam");
        join("Kim");
    }

    /** Starts a round and runs it to the seek phase. */
    private void toSeek() {
        host.startRound();
        int guard = 0;
        while (link.state.phase != Phase.SEEK && guard++ < 10) finishPhase();
        assertEquals(Phase.SEEK, link.state.phase);
    }

    @Test
    void joinsAreCountedAndKeysBound() {
        assertEquals(4, link.state.players.size(), "host + 3");
        assertEquals("key-Alex", p("Alex").pk);
        assertEquals("dh-Alex", p("Alex").dk);
        // someone else claiming Alex's name while Alex is connected gets nowhere
        Envelope fake = env(Msg.JOIN, "Alex", Map.of());
        fake.f = UUID.randomUUID();
        fake.k = "evil";
        host.handle(fake);
        assertEquals(4, link.state.players.size());
        assertEquals("key-Alex", p("Alex").pk);
    }

    @Test
    void readyCheckHoldsTheStartOnce() {
        link.state.settings.readyCheck = true;
        host.startRound();
        assertEquals(Phase.LOBBY, link.state.phase);
        assertTrue(link.local.get(link.local.size() - 1).contains("not_ready"));
        host.startRound(); // second click starts anyway
        assertEquals(Phase.SPIN, link.state.phase);
    }

    @Test
    void fullRoundNormalMode() {
        toSeek();
        GameState st = link.state;
        assertEquals(1, st.seekerIds.size());
        PlayerEntry seeker = st.player(st.seekerIds.get(0));
        assertEquals(Role.SEEKER, seeker.role);
        assertTrue(seeker.balls < 0, "unlimited tag balls by default");
        List<PlayerEntry> hiders = new ArrayList<>();
        for (PlayerEntry q : st.players) if (q.role == Role.HIDER) hiders.add(q);
        assertEquals(2, hiders.size(), "the host referees, so 3 players: 1 seeker, 2 hiders");
        // a tag from far away is refused, a close one counts
        pos(seeker.name, 10, 10);
        pos(hiders.get(0).name, 60, 60);
        host.handle(env(Msg.FOUND_CLAIM, seeker.name, Map.of("id", hiders.get(0).id.toString(), "via", "melee")));
        assertFalse(hiders.get(0).found);
        pos(hiders.get(0).name, 12, 10);
        host.handle(env(Msg.FOUND_CLAIM, seeker.name, Map.of("id", hiders.get(0).id.toString(), "via", "melee")));
        assertTrue(hiders.get(0).found);
        assertTrue(seeker.points >= 5);
        // a hider can't tag anyone
        host.handle(env(Msg.FOUND_CLAIM, hiders.get(1).name, Map.of("id", seeker.id.toString(), "via", "melee")));
        assertEquals(Role.SEEKER, seeker.role);
        pos(hiders.get(1).name, 11, 11);
        host.handle(env(Msg.FOUND_CLAIM, seeker.name, Map.of("id", hiders.get(1).id.toString(), "via", "melee")));
        assertEquals(Phase.REVEAL, st.phase, "everyone found ends the round");
        assertNotNull(st.result);
        finishPhase();
        assertEquals(Phase.LOBBY, st.phase);
        assertTrue(st.seekerIds.isEmpty());
    }

    @Test
    void twoSeekersMeansTwoSpins() {
        link.state.settings.seekers = 2;
        host.startRound();
        assertEquals(Phase.SPIN, link.state.phase);
        finishPhase();
        assertEquals(Phase.SPIN, link.state.phase, "spins again for the second seeker");
        finishPhase();
        assertEquals(2, link.state.seekerCount());
    }

    @Test
    void shieldBlocksOneTag() {
        toSeek();
        GameState st = link.state;
        PlayerEntry seeker = st.player(st.seekerIds.get(0));
        PlayerEntry hider = null;
        for (PlayerEntry q : st.players) if (q.role == Role.HIDER) hider = q;
        st.settings.powerups = Settings.Powerups.TIMED;
        hider.items.add(Powerups.SHIELD);
        host.handle(env(Msg.USE_ITEM, hider.name, Map.of("item", Powerups.SHIELD)));
        assertTrue(hider.items.isEmpty());
        pos(seeker.name, 10, 10);
        pos(hider.name, 11, 10);
        host.handle(env(Msg.FOUND_CLAIM, seeker.name, Map.of("id", hider.id.toString(), "via", "melee")));
        assertFalse(hider.found, "the shield took it");
        host.handle(env(Msg.FOUND_CLAIM, seeker.name, Map.of("id", hider.id.toString(), "via", "melee")));
        assertTrue(hider.found);
    }

    @Test
    void ballsRunOut() {
        toSeek();
        GameState st = link.state;
        st.settings.ballAmmo = 2;
        PlayerEntry seeker = st.player(st.seekerIds.get(0));
        seeker.balls = 2;
        Map<String, Object> t = Map.of("x", 1.0, "y", 1.0, "z", 1.0, "vx", 1.0, "vy", 0.0, "vz", 0.0);
        for (int i = 0; i < 3; i++) {
            host.handle(env(Msg.THROW, seeker.name, t));
            try {
                Thread.sleep(TagBall.COOLDOWN_MS);
            } catch (InterruptedException ignored) {
            }
        }
        assertEquals(0, seeker.balls);
        assertEquals(2, Collections.frequency(link.sent, Msg.THROWN), "the third throw had no ball");
        assertTrue(seeker.ballNext > 0, "one is on its way back");
    }

    @Test
    void sardinesFindersJoinTheHider() {
        link.state.settings.mode = Settings.Mode.SARDINES;
        toSeek();
        GameState st = link.state;
        PlayerEntry sardine = st.player(st.seekerIds.get(0));
        assertEquals(Role.HIDER, sardine.role, "the wheel picks who hides");
        assertEquals(2, st.seekerCount());
        PlayerEntry finder = null;
        for (PlayerEntry q : st.players) if (q.role == Role.SEEKER) finder = q;
        pos(sardine.name, 50, 50);
        pos(finder.name, 51, 50);
        host.handle(env(Msg.FOUND_CLAIM, finder.name, Map.of("id", sardine.id.toString(), "via", "melee")));
        assertEquals(Role.HIDER, finder.role);
        assertEquals(Phase.REVEAL, st.phase, "one seeker left: they lose");
        assertTrue(st.result.contains("last_seeker_loses"));
    }

    @Test
    void hotPotatoSwapsRoles() {
        link.state.settings.mode = Settings.Mode.HOT_POTATO;
        toSeek();
        GameState st = link.state;
        PlayerEntry it = st.player(st.seekerIds.get(0));
        PlayerEntry other = null;
        for (PlayerEntry q : st.players) if (q.role == Role.HIDER) other = q;
        pos(it.name, 10, 10);
        pos(other.name, 11, 10);
        host.handle(env(Msg.FOUND_CLAIM, it.name, Map.of("id", other.id.toString(), "via", "melee")));
        assertEquals(Role.HIDER, it.role);
        assertEquals(Role.SEEKER, other.role);
        // no instant tag-back
        host.handle(env(Msg.FOUND_CLAIM, other.name, Map.of("id", it.id.toString(), "via", "melee")));
        assertEquals(Role.HIDER, it.role);
        assertEquals(Phase.SEEK, st.phase, "only the timer ends hot potato");
    }

    @Test
    void teamsHuntEachOther() {
        link.state.settings.mode = Settings.Mode.TEAMS;
        join("Lee");
        toSeek();
        GameState st = link.state;
        List<PlayerEntry> red = new ArrayList<>(), blue = new ArrayList<>();
        for (PlayerEntry q : st.players) {
            if (q.team == 1) red.add(q);
            if (q.team == 2) blue.add(q);
        }
        assertEquals(2, red.size());
        assertEquals(2, blue.size());
        // teammates can't tag each other
        pos(red.get(0).name, 10, 10);
        pos(red.get(1).name, 11, 10);
        host.handle(env(Msg.FOUND_CLAIM, red.get(0).name, Map.of("id", red.get(1).id.toString(), "via", "melee")));
        assertFalse(red.get(1).found);
        for (PlayerEntry b : blue) {
            pos(b.name, 11, 11);
            host.handle(env(Msg.FOUND_CLAIM, red.get(0).name, Map.of("id", b.id.toString(), "via", "melee")));
        }
        assertEquals(Phase.REVEAL, st.phase);
        assertTrue(st.result.contains("red_wins"));
    }

    @Test
    void tauntPlaysWhereTheHostSawYou() {
        toSeek();
        GameState st = link.state;
        PlayerEntry hider = null;
        for (PlayerEntry q : st.players) if (q.role == Role.HIDER) hider = q;
        host.handle(env(Msg.TAUNT_REQ, hider.name, Map.of("s", 0)));
        assertFalse(link.sent.contains(Msg.TAUNT), "no position yet: no taunt");
        pos(hider.name, 40, 40);
        host.handle(env(Msg.TAUNT_REQ, hider.name, Map.of("s", 0)));
        assertTrue(link.sent.contains(Msg.TAUNT));
        int before = Collections.frequency(link.sent, Msg.TAUNT);
        host.handle(env(Msg.TAUNT_REQ, hider.name, Map.of("s", 0)));
        assertEquals(before, Collections.frequency(link.sent, Msg.TAUNT), "that taunt is cooling down");
    }
}
