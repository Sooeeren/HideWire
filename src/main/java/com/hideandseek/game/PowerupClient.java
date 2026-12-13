package com.hideandseek.game;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.hideandseek.net.Envelope;
import com.hideandseek.net.Session;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import org.joml.Vector3f;

import java.util.*;

/** What powerups look like on this client: decoys, smoke, ghost footsteps, footprints, radar, heartbeat. */
public final class PowerupClient {
    private static final Map<String, DecoyEntity> DECOYS = new HashMap<>();
    private static final Map<String, Long> DECOY_UNTIL = new HashMap<>();
    private record Smoke(String id, double x, double y, double z, long until) { }
    private static final List<Smoke> SMOKES = new ArrayList<>();
    private static final Set<String> SMOKED = new HashSet<>();
    private static final List<double[]> FOOTPRINTS = new ArrayList<>();
    private static long footprintsUntil;
    /** Radar: direction (degrees, Minecraft yaw) to the nearest seeker, until (wall clock). */
    public static float radarYaw;
    public static long radarUntil;
    /** Heartbeat: 0 (nobody near) .. 3 (very close), until (wall clock). */
    public static int heartLevel;
    public static long heartUntil;
    private static int nextEntityId = -2_000_000;
    private static int ticks;

    private PowerupClient() { }

    public static void reset() {
        MinecraftClient mc = MinecraftClient.getInstance();
        for (DecoyEntity d : DECOYS.values()) removeDecoy(mc, d);
        DECOYS.clear();
        DECOY_UNTIL.clear();
        SMOKES.clear();
        SMOKED.clear();
        FOOTPRINTS.clear();
        footprintsUntil = 0;
        radarUntil = 0;
        heartUntil = 0;
    }

    private static void removeDecoy(MinecraftClient mc, DecoyEntity d) {
        if (mc.world != null) mc.world.removeEntity(d.getId(), Entity.RemovalReason.DISCARDED);
    }

    // ------------------------------------------------------------------ messages from the host

    public static void onDecoy(Envelope e) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return;
        String id = e.s("id");
        UUID owner;
        try {
            owner = UUID.fromString(e.s("owner"));
        } catch (Exception ex) {
            return;
        }
        DecoyEntity old = DECOYS.remove(id);
        if (old != null) removeDecoy(mc, old);
        DecoyEntity d = new DecoyEntity(mc.world, id, owner, e.s("name"));
        d.setId(nextEntityId--);
        d.refreshPositionAndAngles(e.d("x"), e.d("y"), e.d("z"), (float) e.d("yaw"), 0);
        d.setHeadYaw((float) e.d("yaw"));
        d.setBodyYaw((float) e.d("yaw"));
        com.hideandseek.compat.Compat.addClientEntity(mc.world, d);
        DECOYS.put(id, d);
        DECOY_UNTIL.put(id, System.currentTimeMillis() + Powerups.DECOY_MS);
    }

    public static void onDecoyGone(String id) {
        DecoyEntity d = DECOYS.remove(id);
        DECOY_UNTIL.remove(id);
        if (d == null) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world != null) {
            for (int i = 0; i < 20; i++) {
                mc.world.addParticle(ParticleTypes.POOF, d.getX() + (Math.random() - 0.5), d.getY() + Math.random() * 2,
                        d.getZ() + (Math.random() - 0.5), 0, 0.05, 0);
            }
            mc.world.playSound(d.getX(), d.getY(), d.getZ(), SoundEvents.ENTITY_ILLUSIONER_MIRROR_MOVE, SoundCategory.PLAYERS, 1f, 1f, false);
        }
        removeDecoy(mc, d);
    }

    public static void onSmoke(Envelope e) {
        SMOKES.add(new Smoke(e.s("id"), e.d("x"), e.d("y"), e.d("z"), System.currentTimeMillis() + Powerups.SMOKE_MS));
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world != null) mc.world.playSound(e.d("x"), e.d("y"), e.d("z"), SoundEvents.ENTITY_GENERIC_EXTINGUISH_FIRE, SoundCategory.PLAYERS, 1.5f, 0.6f, false);
    }

    public static void onRadar(Envelope e) {
        radarYaw = (float) e.d("yaw");
        radarUntil = System.currentTimeMillis() + 1500;
    }

    public static void onHeartbeat(Envelope e) {
        heartLevel = e.i("level", 0);
        heartUntil = System.currentTimeMillis() + 1500;
    }

    public static void onFootprints(Envelope e) {
        FOOTPRINTS.clear();
        JsonElement pts = e.body().get("pts");
        if (pts instanceof JsonArray arr) {
            for (JsonElement p : arr) {
                JsonArray a = p.getAsJsonArray();
                FOOTPRINTS.add(new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()});
            }
        }
        footprintsUntil = System.currentTimeMillis() + 15000;
    }

    // ------------------------------------------------------------------ effects

    /** Ghost: seekers' clients don't draw a ghosted hider at all. */
    public static boolean hiddenGhost(Entity entity) {
        if (!(entity instanceof PlayerEntity pl) || entity instanceof DecoyEntity) return false;
        Session s = Session.get();
        if (s == null || s.state.phase != Phase.SEEK) return false;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (pl == mc.player) return false;
        GameState st = s.state;
        PlayerEntry me = st.player(s.selfId), them = st.playerFor(pl.getUuid(), pl.getGameProfile().getName());
        if (them == null || !them.has(Powerups.GHOST, s.hostNow())) return false;
        return st.canTag(me, them); // their hunters can't see them; teammates can
    }

    /** X-ray: this client's seeker sees hiders outlined. */
    public static boolean xrayOutline(Entity entity) {
        if (!(entity instanceof PlayerEntity pl) || entity instanceof DecoyEntity) return false;
        Session s = Session.get();
        if (s == null) return false;
        GameState st = s.state;
        PlayerEntry me = st.player(s.selfId);
        if (me == null || !me.has(Powerups.XRAY, s.hostNow())) return false;
        return st.canTag(me, st.playerFor(pl.getUuid(), pl.getGameProfile().getName()));
    }

    /** Slow seekers: movement multiplier for this client's player. */
    public static float moveFactor() {
        Session s = Session.get();
        if (s == null) return 1f;
        PlayerEntry me = s.state.player(s.selfId);
        return me != null && me.role == Role.SEEKER && me.has(Powerups.SLOW, s.hostNow()) ? 0.6f : 1f;
    }

    public static void tick(MinecraftClient mc, Session s) {
        ticks++;
        if (mc.world == null || mc.player == null) return;
        long now = System.currentTimeMillis();
        GameState st = s.state;
        if (st.phase != Phase.SEEK && !DECOYS.isEmpty()) reset();
        // expire decoys
        for (Iterator<Map.Entry<String, Long>> it = DECOY_UNTIL.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, Long> en = it.next();
            if (en.getValue() > now) continue;
            DecoyEntity d = DECOYS.remove(en.getKey());
            if (d != null) removeDecoy(mc, d);
            it.remove();
        }
        // smoke clouds
        PlayerEntry me = st.player(s.selfId);
        ClientPlayerEntity p = mc.player;
        for (Iterator<Smoke> it = SMOKES.iterator(); it.hasNext(); ) {
            Smoke sm = it.next();
            if (sm.until < now) {
                it.remove();
                continue;
            }
            for (int i = 0; i < 6; i++) {
                double a = Math.random() * Math.PI * 2, r = Math.random() * Powerups.SMOKE_RADIUS;
                mc.world.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, sm.x + Math.cos(a) * r, sm.y + Math.random() * 2.5,
                        sm.z + Math.sin(a) * r, 0, 0.01, 0);
            }
            boolean hunter = me != null && me.role == Role.SEEKER;
            if (hunter && !SMOKED.contains(sm.id) && p.squaredDistanceTo(sm.x, sm.y, sm.z) < Powerups.SMOKE_RADIUS * Powerups.SMOKE_RADIUS) {
                SMOKED.add(sm.id);
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.BLINDNESS, 80, 0, false, false, false));
            }
        }
        // footprints: little white dust where hiders walked
        if (footprintsUntil > now && ticks % 4 == 0) {
            DustParticleEffect dust = new DustParticleEffect(new Vector3f(0.95f, 0.95f, 1f), 0.8f);
            for (double[] f : FOOTPRINTS) {
                if (p.squaredDistanceTo(f[0], f[1], f[2]) > 64 * 64) continue;
                mc.world.addParticle(dust, f[0], f[1] + 0.1, f[2], 0, 0, 0);
            }
        }
        // ghosts leave faint footsteps for the seekers who can't see them
        if (ticks % 5 == 0 && st.phase == Phase.SEEK) {
            for (PlayerEntity pl : mc.world.getPlayers()) {
                if (!hiddenGhost(pl)) continue;
                double moved = Math.hypot(pl.getX() - pl.prevX, pl.getZ() - pl.prevZ);
                if (moved > 0.02 && pl.isOnGround()) {
                    mc.world.addParticle(ParticleTypes.SMOKE, pl.getX(), pl.getY() + 0.05, pl.getZ(), 0, 0.005, 0);
                }
            }
        }
        // heartbeat sound for the seeker who used it
        if (heartUntil > now && heartLevel > 0) {
            int every = heartLevel == 3 ? 8 : heartLevel == 2 ? 14 : 24;
            if (ticks % every == 0) ClientEvents.ui(SoundEvents.BLOCK_NOTE_BLOCK_BASEDRUM.value(), 0.7f);
        }
    }

    /** Hit something with the tag ball or a punch: was it a decoy? */
    public static DecoyEntity decoyOf(Entity e) {
        return e instanceof DecoyEntity d ? d : null;
    }
}
