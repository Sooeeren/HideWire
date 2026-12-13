package com.hideandseek.game;

import com.hideandseek.map.Geometry;
import com.hideandseek.map.Zone;
import com.hideandseek.net.Msg;
import com.hideandseek.net.Session;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.joml.Vector3f;

import java.util.Map;

/** Per-tick logic for the local player: boundary check, position heartbeat, seeker blind. */
public final class ClientGame {
    public static boolean seekerBlind;
    public static boolean boundaryActive;
    public static boolean enforce;
    public static boolean inside = true;
    public static double distToEdge;
    public static double[] nearestEdge;
    public static int outTicks;
    public static boolean outSent;
    public static long lastTauntSent;
    /** True while this player is flying (or in spectator mode) during the round: the screen is blacked out. */
    public static boolean flyBlocked;
    private static int flyTicks;
    /** True while the seeker's camera is detached from their body (a freecam mod): the screen is blacked out. */
    public static boolean camBlocked;
    private static int camTicks;
    /** Where this hider stood when the seek phase began, and how far they are from it now (-1 = not tracked). */
    private static double[] spot;
    /** The spot the host recorded (it decides when you've strayed), and for which round. */
    private static double[] hostSpot;
    private static int hostSpotRound = -1;
    public static double spotDist = -1;
    private static Phase lastPhase;

    private static int ticks;
    private static int lastPhaseRound = -1;

    private ClientGame() { }

    public static void reset() {
        seekerBlind = false;
        flyBlocked = false;
        flyTicks = 0;
        camBlocked = false;
        camTicks = 0;
        spot = null;
        hostSpot = null;
        spotDist = -1;
        lastPhase = null;
        boundaryActive = false;
        enforce = false;
        inside = true;
        outTicks = 0;
        outSent = false;
        lastTauntSent = 0;
        clearBlindness(MinecraftClient.getInstance().player);
        StageClient.reset();
        PowerupClient.reset();
        TaskClient.reset();
    }

    /** Called every tick while not in a room: nothing of ours may linger (frozen movement, blindness). */
    public static void noSession(MinecraftClient mc) {
        seekerBlind = false;
        flyBlocked = false;
        camBlocked = false;
        if (blindApplied) clearBlindness(mc.player);
    }

    private static void clearBlindness(ClientPlayerEntity p) {
        if (blindApplied && p != null) p.removeStatusEffect(StatusEffects.BLINDNESS);
        blindApplied = false;
    }

    public static void tick(MinecraftClient mc, Session s) {
        ticks++;
        GameState st = s.state;
        ClientPlayerEntity p = mc.player;
        PlayerEntry me = st.player(s.selfId);
        seekerBlind = st.phase == Phase.HIDE && st.isSeeker(s.selfId);
        if (st.round != lastPhaseRound) {
            lastPhaseRound = st.round;
            lastTauntSent = 0;
            com.hideandseek.ui.TauntScreen.resetCooldowns();
        }
        if (p == null) {
            boundaryActive = false;
            enforce = false;
            return;
        }

        StageClient.tick(mc, s);
        PowerupClient.tick(mc, s);
        TaskClient.tick(mc, s);
        antiFly(s, p, me);
        antiFreecam(mc, s, p);
        trackSpot(st, p, me);
        blindfold(mc, p);

        int every = st.phase == Phase.SEEK ? 10 : 20; // twice a second while seeking: tighter tag checks
        if (ticks % every == 0 && st.phase != Phase.LOBBY) {
            s.request(Msg.POS, Map.of("x", p.getX(), "y", p.getY(), "z", p.getZ(), "in", inside));
        }

        Zone z = st.zone();
        boolean active = me != null && (
                (me.role == Role.HIDER && !me.found && (st.phase == Phase.HIDE || st.phase == Phase.SEEK))
                        || (me.role == Role.SEEKER && st.phase == Phase.SEEK));
        enforce = z != null && active;
        boundaryActive = z != null && me != null && me.role != Role.SPECTATOR
                && (enforce || st.phase == Phase.GATHER);

        if (z != null) {
            inside = st.inPlay(p.getX(), p.getY(), p.getZ(), s.hostNow());
            nearestEdge = Geometry.nearestOnEdge(z.points, p.getX(), p.getZ());
            distToEdge = nearestEdge[2];
            double[] c = st.shrinkCenter();
            if (c != null && z.contains(p.getX(), p.getY(), p.getZ())) {
                // the circle is the nearer edge: point at it instead
                double r = st.shrinkRadius(s.hostNow()), d = Math.hypot(p.getX() - c[0], p.getZ() - c[1]);
                double toCircle = Math.abs(r - d);
                if (toCircle < distToEdge || d > r) {
                    double k = d < 1e-6 ? 0 : r / d;
                    nearestEdge = new double[]{c[0] + (p.getX() - c[0]) * k, c[1] + (p.getZ() - c[1]) * k, toCircle, -1};
                    distToEdge = toCircle;
                }
            }
        } else {
            inside = true;
        }

        if (enforce) {
            if (!inside) {
                outTicks++;
                if (outTicks == 1) {
                    ClientEvents.title(Text.literal("YOU ARE OUT OF THE AREA!").formatted(Formatting.RED),
                            Text.literal("Go back within " + st.settings.outGrace + " seconds"));
                    ClientEvents.ui(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.6f);
                }
                if (!outSent && outTicks % 20 == 0) ClientEvents.ui(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 1.4f);
                if (!outSent && outTicks >= st.settings.outGrace * 20) {
                    outSent = true;
                    s.request(Msg.OUT, Map.of("x", p.getX(), "y", p.getY(), "z", p.getZ()));
                }
            } else {
                if (outSent) s.request(Msg.BACK_IN, null);
                if (outTicks > 0) ClientEvents.ui(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.5f);
                outTicks = 0;
                outSent = false;
                if (distToEdge < 6 && ticks % 4 == 0 && nearestEdge[3] >= 0) borderParticles(mc, z, p);
            }
        } else {
            if (outSent) s.request(Msg.BACK_IN, null);
            outTicks = 0;
            outSent = false;
        }
    }

    /**
     * No flying during hide and seek (e.g. a paid /fly on the server): switch flight off,
     * and if the server keeps us flying (or we're in spectator), black out the screen and tell the host.
     */
    private static void antiFly(Session s, ClientPlayerEntity p, PlayerEntry me) {
        GameState st = s.state;
        boolean rules = me != null && me.role != Role.SPECTATOR && (st.phase == Phase.HIDE || st.phase == Phase.SEEK);
        boolean flying = p.getAbilities().flying || p.isSpectator();
        if (!rules || !flying) {
            flyBlocked = false;
            flyTicks = 0;
            return;
        }
        if (p.getAbilities().flying) {
            p.getAbilities().flying = false;
            p.sendAbilitiesUpdate();
        }
        flyTicks++;
        // still flying after the server had time to answer -> block the view
        flyBlocked = flyTicks > 10 || p.isSpectator();
        if (flyTicks == 1 || flyTicks % 200 == 0) s.request(Msg.FLYING, null);
        if (flyTicks == 1) {
            ClientEvents.title(Text.literal("No flying!").formatted(Formatting.RED), Text.literal("Flying is not allowed during hide and seek"));
        }
    }

    /**
     * No freecam for seekers: freecam mods move the camera to a separate, invisible entity.
     * While a seeker's camera isn't their own player, black out the screen, try to switch the
     * Freecam mod off, and tell the host. Third person (F5) is not affected.
     */
    private static void antiFreecam(MinecraftClient mc, Session s, ClientPlayerEntity p) {
        GameState st = s.state;
        boolean rules = st.isSeeker(s.selfId) && (st.phase == Phase.HIDE || st.phase == Phase.SEEK);
        boolean detached = mc.getCameraEntity() != null && mc.getCameraEntity() != p;
        if (!rules || !detached) {
            camBlocked = false;
            camTicks = 0;
            return;
        }
        camBlocked = true;
        camTicks++;
        if (camTicks % 40 == 1) FreecamCompat.tryDisable();
        if (camTicks == 1 || camTicks % 200 == 0) s.request(Msg.FREECAM, null);
        if (camTicks == 1) {
            ClientEvents.title(Text.literal("No freecam!").formatted(Formatting.RED), Text.literal("Seekers can't use freecam"));
        }
    }

    /** Remembers where this hider was when seeking started, for the "stay near your spot" warning. */
    private static void trackSpot(GameState st, ClientPlayerEntity p, PlayerEntry me) {
        if (st.phase != lastPhase) {
            lastPhase = st.phase;
            spot = null;
        }
        boolean tracked = st.settings.spotRadius > 0 && st.phase == Phase.SEEK
                && me != null && me.role == Role.HIDER && !me.found;
        if (!tracked) {
            spot = null;
            spotDist = -1;
            return;
        }
        if (hostSpot != null && hostSpotRound == st.round) spot = hostSpot;
        else if (spot == null) spot = new double[]{p.getX(), p.getY(), p.getZ()}; // until the host's arrives
        spotDist = Math.sqrt(p.squaredDistanceTo(spot[0], spot[1], spot[2]));
    }

    public static void onHostSpot(int round, double x, double y, double z) {
        hostSpot = new double[]{x, y, z};
        hostSpotRound = round;
    }

    /**
     * Backup for the black screen: some zoom mods (and F1) hide the HUD, which would hide the blackout too.
     * While the seeker must not look, keep the HUD on and add a client-side blindness effect so the world
     * stays dark even if something skips our overlay. The server never hears about it.
     */
    private static boolean blindApplied;

    private static void blindfold(MinecraftClient mc, ClientPlayerEntity p) {
        boolean want = seekerBlind || flyBlocked || camBlocked;
        if (want) {
            mc.options.hudHidden = false;
            p.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 60, 0, false, false, false));
            blindApplied = true;
        } else {
            clearBlindness(p);
        }
    }

    /** Red dust along the nearby edge so you can see the border before you cross it. */
    private static void borderParticles(MinecraftClient mc, Zone z, ClientPlayerEntity p) {
        if (mc.world == null || nearestEdge == null) return;
        int seg = (int) nearestEdge[3];
        int[] a = z.points.get(seg), b = z.points.get((seg + 1) % z.points.size());
        double dx = b[0] - a[0], dz = b[1] - a[1];
        double len = Math.hypot(dx, dz);
        if (len < 1e-6) return;
        dx /= len;
        dz /= len;
        DustParticleEffect dust = new DustParticleEffect(new Vector3f(1f, 0.15f, 0.15f), 1.2f);
        for (int k = -4; k <= 4; k++) {
            double x = nearestEdge[0] + dx * k, zz = nearestEdge[1] + dz * k;
            // stay on the segment
            double t = ((x - a[0]) * dx + (zz - a[1]) * dz);
            if (t < 0 || t > len) continue;
            for (int h = 0; h < 3; h++) {
                mc.world.addParticle(dust, x, p.getY() + h * 0.8 + mc.world.random.nextDouble() * 0.5, zz, 0, 0, 0);
            }
        }
    }
}
