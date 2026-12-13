package com.hideandseek.game;

import com.hideandseek.net.Envelope;
import com.hideandseek.net.Msg;
import com.hideandseek.net.Session;
import com.hideandseek.ui.Hud;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The seeker's "tag ball": a snowball that only exists in the mod. Nothing is spawned on the Minecraft
 * server, so it works on any server and in any game mode. The thrower's client flies it and checks hits;
 * everyone else just sees it (the host relays the throw).
 */
public final class TagBall {
    public static final long COOLDOWN_MS = 1500;
    private static final double SPEED = 1.6, GRAVITY = 0.03, DRAG = 0.99;
    private static final int MAX_TICKS = 100;
    private static ItemStack stack; // made on first render, so the host logic can load without the game (tests)

    private static final class Ball {
        double x, y, z, px, py, pz, vx, vy, vz;
        int age;
        boolean mine;
    }

    private static final List<Ball> BALLS = new ArrayList<>();
    public static long lastThrow;

    private TagBall() { }

    public static void reset() {
        BALLS.clear();
        lastThrow = 0;
    }

    /** May this player throw at all (role and mode)? */
    public static boolean mayThrow(GameState st, PlayerEntry p) {
        return st.hunts(p);
    }

    /** Can the local player throw right now (ignoring the cooldown)? */
    public static boolean canThrow(Session s) {
        if (s == null) return false;
        GameState st = s.state;
        return st.settings.tagBall && st.phase == Phase.SEEK && mayThrow(st, st.player(s.selfId)) && !ClientGame.seekerBlind;
    }

    /** Tag balls held by the local player (-1 = unlimited). */
    public static int ballsLeft(Session s) {
        PlayerEntry me = s.state.player(s.selfId);
        return me == null ? -1 : me.balls;
    }

    public static long cooldownLeft() {
        return Math.max(0, COOLDOWN_MS - (System.currentTimeMillis() - lastThrow));
    }

    /** Key pressed: throw from the eyes in the look direction. */
    public static void throwBall(MinecraftClient mc, Session s) {
        ClientPlayerEntity p = mc.player;
        if (p == null || s == null) return;
        if (!canThrow(s)) {
            if (!s.state.settings.tagBall) Hud.toast("The host turned the tag ball off.", 0xFF888888);
            else Hud.toast("Only seekers can throw tag balls, during the seek phase.", 0xFF888888);
            return;
        }
        if (cooldownLeft() > 0) return;
        if (ballsLeft(s) == 0) {
            Hud.toast("Out of tag balls: the next one comes back soon.", 0xFF888888);
            return;
        }
        lastThrow = System.currentTimeMillis();
        Vec3d eye = p.getEyePos(), dir = p.getRotationVec(1f);
        double x = eye.x + dir.x * 0.3, y = eye.y - 0.1 + dir.y * 0.3, z = eye.z + dir.z * 0.3;
        double vx = dir.x * SPEED, vy = dir.y * SPEED, vz = dir.z * SPEED;
        PlayerEntry me = s.state.player(s.selfId);
        int n = me != null && me.has(Powerups.SCATTER, s.hostNow()) ? 5 : 1;
        spawnVolley(x, y, z, vx, vy, vz, n, true);
        s.request(Msg.THROW, Map.of("x", x, "y", y, "z", z, "vx", vx, "vy", vy, "vz", vz, "n", n));
        p.swingHand(net.minecraft.util.Hand.MAIN_HAND);
    }

    /** Someone else's throw, relayed by the host. */
    public static void onThrown(Session s, Envelope e) {
        if (s.selfId.toString().equals(e.s("by"))) return; // ours is already flying
        spawnVolley(e.d("x"), e.d("y"), e.d("z"), e.d("vx"), e.d("vy"), e.d("vz"), Math.max(1, e.i("n", 1)), false);
    }

    /** Scatter shot: the same throw fanned out in a cone (the same on every client). */
    private static final double[][] CONE = {{0, 0}, {9, 0}, {-9, 0}, {0, 7}, {0, -7}};

    private static void spawnVolley(double x, double y, double z, double vx, double vy, double vz, int n, boolean mine) {
        double speed = Math.sqrt(vx * vx + vy * vy + vz * vz);
        double yaw = Math.atan2(vz, vx), pitch = Math.asin(Math.max(-1, Math.min(1, vy / Math.max(1e-9, speed))));
        for (int k = 0; k < Math.min(n, CONE.length); k++) {
            double yw = yaw + Math.toRadians(CONE[k][0]), pt = pitch + Math.toRadians(CONE[k][1]);
            spawn(x, y, z, Math.cos(pt) * Math.cos(yw) * speed, Math.sin(pt) * speed, Math.cos(pt) * Math.sin(yw) * speed, mine);
        }
    }

    private static void spawn(double x, double y, double z, double vx, double vy, double vz, boolean mine) {
        Ball b = new Ball();
        b.x = b.px = x;
        b.y = b.py = y;
        b.z = b.pz = z;
        b.vx = vx;
        b.vy = vy;
        b.vz = vz;
        b.mine = mine;
        BALLS.add(b);
        while (BALLS.size() > 40) BALLS.remove(0);
        sound(SoundEvents.ENTITY_SNOWBALL_THROW, x, y, z, 0.5f, 0.4f / ((float) Math.random() * 0.4f + 0.8f));
    }

    public static void tick(MinecraftClient mc, Session s) {
        if (BALLS.isEmpty()) return;
        if (mc.world == null || mc.player == null || s == null || (s.state.phase != Phase.SEEK && s.state.phase != Phase.REVEAL)) {
            BALLS.clear();
            return;
        }
        for (Iterator<Ball> it = BALLS.iterator(); it.hasNext(); ) {
            if (step(mc, s, it.next())) it.remove();
        }
    }

    /** Moves one ball one tick. Returns true when it's gone. */
    private static boolean step(MinecraftClient mc, Session s, Ball b) {
        b.px = b.x;
        b.py = b.y;
        b.pz = b.z;
        Vec3d from = new Vec3d(b.x, b.y, b.z), to = new Vec3d(b.x + b.vx, b.y + b.vy, b.z + b.vz);

        BlockHitResult block = mc.world.raycast(new RaycastContext(from, to, RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, mc.player));
        Vec3d end = block.getType() == HitResult.Type.MISS ? to : block.getPos();

        // closest player along the path (never the thrower)
        PlayerEntity hitPlayer = null;
        double best = Double.MAX_VALUE;
        Vec3d hitPos = null;
        for (PlayerEntity pl : mc.world.getPlayers()) {
            if (b.mine && pl == mc.player) continue;
            if (!b.mine && b.age < 3 && pl.squaredDistanceTo(from) < 4) continue; // the thrower, on others' screens
            if (pl.isSpectator() || !inGame(s, pl)) continue;
            Box box = pl.getBoundingBox().expand(0.3);
            Optional<Vec3d> h = box.raycast(from, end);
            if (h.isEmpty()) continue;
            double d = from.squaredDistanceTo(h.get());
            if (d < best) {
                best = d;
                hitPlayer = pl;
                hitPos = h.get();
            }
        }

        if (hitPlayer != null) {
            poof(mc, hitPos);
            if (b.mine) onHitPlayer(mc, s, hitPlayer);
            return true;
        }
        if (block.getType() != HitResult.Type.MISS) {
            poof(mc, end);
            return true;
        }
        b.x = to.x;
        b.y = to.y;
        b.z = to.z;
        b.vx *= DRAG;
        b.vy = b.vy * DRAG - GRAVITY;
        b.vz *= DRAG;
        return ++b.age > MAX_TICKS;
    }

    /** The ball flies through anyone who isn't playing: other people on the server, spectators, found hiders. */
    private static boolean inGame(Session s, PlayerEntity pl) {
        PlayerEntry pe = s.state.playerFor(pl.getUuid(), pl.getGameProfile().getName());
        if (pe == null || pe.role == Role.SPECTATOR) return false;
        return !(pe.role == Role.HIDER && pe.found);
    }

    private static void onHitPlayer(MinecraftClient mc, Session s, PlayerEntity target) {
        GameState st = s.state;
        if (target instanceof DecoyEntity d) {
            s.request(Msg.FOUND_CLAIM, Map.of("via", "decoy", "decoy", d.decoyId));
            return;
        }
        PlayerEntry pe = st.playerFor(target.getUuid(), target.getGameProfile().getName());
        if (!st.canTag(st.player(s.selfId), pe)) return;
        int dist = (int) Math.round(mc.player.getPos().distanceTo(target.getPos()));
        s.request(Msg.FOUND_CLAIM, Map.of("id", pe.id.toString(), "name", pe.name, "via", "ball", "dist", dist));
        ClientEvents.ui(SoundEvents.ENTITY_ARROW_HIT_PLAYER, 1f);
    }

    private static void poof(MinecraftClient mc, Vec3d at) {
        for (int i = 0; i < 8; i++) {
            mc.world.addParticle(ParticleTypes.ITEM_SNOWBALL, at.x, at.y, at.z,
                    (Math.random() - 0.5) * 0.2, Math.random() * 0.15, (Math.random() - 0.5) * 0.2);
        }
        sound(SoundEvents.BLOCK_SNOW_BREAK, at.x, at.y, at.z, 0.8f, 1.2f);
    }

    private static void sound(SoundEvent sound, double x, double y, double z, float volume, float pitch) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world != null) mc.world.playSound(x, y, z, sound, SoundCategory.PLAYERS, volume, pitch, false);
    }

    /** Draws the flying balls as snowball items facing the camera. */
    public static void render(MatrixStack m, VertexConsumerProvider consumers, Camera camera, float tickDelta) {
        if (BALLS.isEmpty()) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.world == null) return;
        Vec3d cam = camera.getPos();
        for (Ball b : BALLS) {
            double x = b.px + (b.x - b.px) * tickDelta, y = b.py + (b.y - b.py) * tickDelta, z = b.pz + (b.z - b.pz) * tickDelta;
            if (cam.squaredDistanceTo(x, y, z) < 0.5) continue; // right in front of our eyes
            m.push();
            m.translate(x - cam.x, y - cam.y, z - cam.z);
            m.multiply(camera.getRotation());
            m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180f));
            m.scale(1.5f, 1.5f, 1.5f);
            mc.getItemRenderer().renderItem(stack == null ? (stack = new ItemStack(Items.SNOWBALL)) : stack, ModelTransformationMode.GROUND, 0xF000F0, OverlayTexture.DEFAULT_UV,
                    m, consumers, mc.world, 0);
            m.pop();
        }
    }
}
