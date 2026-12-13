package com.hideandseek.game;

import com.google.gson.JsonElement;
import com.hideandseek.compat.Compat;
import com.hideandseek.net.Envelope;
import com.hideandseek.net.Session;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;

/** Tasks in the world: light beams for checkpoints and the seeker beacon, the capture ring, spinning coins. */
public final class TaskClient {
    private static final ItemStack COIN = new ItemStack(Items.GOLD_NUGGET);
    /** Checkpoints this hider has reached (the host tells only us). */
    private static final Set<Integer> VISITED = new HashSet<>();
    private static long visitedFor;
    private static int ticks;

    private TaskClient() { }

    public static void reset() {
        VISITED.clear();
    }

    public static void onVisited(Envelope e) {
        VISITED.clear();
        JsonElement ids = e.body().get("ids");
        if (ids != null && ids.isJsonArray()) for (JsonElement i : ids.getAsJsonArray()) VISITED.add(i.getAsInt());
    }

    public static boolean visited(int i) {
        return VISITED.contains(i);
    }

    public static int visitedCount() {
        return VISITED.size();
    }

    private static double groundY(MinecraftClient mc, double x, double z, double fallback) {
        if (mc.world == null) return fallback;
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        if (!mc.world.isChunkLoaded(bx >> 4, bz >> 4)) return fallback;
        int y = mc.world.getTopY(Heightmap.Type.MOTION_BLOCKING_NO_LEAVES, bx, bz);
        // inside a cave or building the top block is far above: stay near the player then
        return Math.abs(y - fallback) > 12 ? fallback : y;
    }

    public static void tick(MinecraftClient mc, Session s) {
        ticks++;
        GameState st = s.state;
        if (st.taskUntil != visitedFor) { // a new checkpoint task
            visitedFor = st.taskUntil;
            if (st.taskUntil == 0) VISITED.clear();
        }
        if (mc.world == null || mc.player == null || st.phase != Phase.SEEK || ticks % 4 != 0) return;
        if (st.capture != null) { // ring of dust around the capture zone
            DustParticleEffect dust = new DustParticleEffect(new Vector3f(1f, 0.8f, 0.2f), 1.3f);
            double y = groundY(mc, st.capture[0], st.capture[1], mc.player.getY());
            for (int i = 0; i < 24; i++) {
                double a = Math.PI * 2 * i / 24 + ticks * 0.02;
                mc.world.addParticle(dust, st.capture[0] + Math.cos(a) * st.capture[2], y + 0.2, st.capture[1] + Math.sin(a) * st.capture[2], 0, 0, 0);
            }
        }
    }

    public static void render(MatrixStack m, VertexConsumerProvider consumers, Camera camera, float tickDelta) {
        Session s = Session.get();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (s == null || mc.player == null || mc.world == null || ClientGame.seekerBlind) return;
        GameState st = s.state;
        if (st.phase != Phase.SEEK) return;
        Vec3d cam = camera.getPos();
        double feet = mc.player.getY();
        VertexConsumer vc = consumers.getBuffer(RenderLayer.getDebugQuads());
        Matrix4f mat = m.peek().getPositionMatrix();
        PlayerEntry me = st.player(s.selfId);
        boolean hiding = me != null && me.role == Role.HIDER && !me.found;
        for (int i = 0; i < st.beacons.size(); i++) {
            double[] b = st.beacons.get(i);
            int rgb = hiding && visited(i) ? 0x66BB6A : 0xFFD54F;
            beam(vc, mat, cam, b[0], b[1], feet - 20, feet + 80, rgb, 0.45f);
        }
        if (st.seekerBeacon != null) beam(vc, mat, cam, st.seekerBeacon[0], st.seekerBeacon[1], feet - 20, feet + 80, 0xEF5350, 0.5f);
        if (st.capture != null) beam(vc, mat, cam, st.capture[0], st.capture[1], feet - 10, feet + 40, 0xFFB300, 0.25f);
        // coins: spinning gold nuggets on the ground
        float spin = (System.currentTimeMillis() % 3600) / 10f;
        for (double[] c : st.coinSpots) {
            if (cam.squaredDistanceTo(c[0], feet, c[1]) > 64 * 64) continue;
            double y = groundY(mc, c[0], c[1], feet) + 0.4 + Math.sin(System.currentTimeMillis() / 300.0 + c[0]) * 0.1;
            m.push();
            m.translate(c[0] - cam.x, y - cam.y, c[1] - cam.z);
            m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(spin));
            m.scale(1.4f, 1.4f, 1.4f);
            mc.getItemRenderer().renderItem(COIN, ModelTransformationMode.GROUND, 0xF000F0, OverlayTexture.DEFAULT_UV, m, consumers, mc.world, 0);
            m.pop();
        }
    }

    /** A see-through vertical light beam (two crossed quads). */
    private static void beam(VertexConsumer vc, Matrix4f mat, Vec3d cam, double x, double z, double y0, double y1, int rgb, float alpha) {
        double d = Math.hypot(x - cam.x, z - cam.z);
        if (d > 200) return;
        double w = 0.35 + d / 120;
        int lo = argb(rgb, alpha), hi = argb(rgb, 0);
        quad(vc, mat, cam, x - w, z, x + w, z, y0, y1, lo, hi);
        quad(vc, mat, cam, x, z - w, x, z + w, y0, y1, lo, hi);
    }

    private static int argb(int rgb, float a) {
        return Math.max(0, Math.min(255, (int) (a * 255))) << 24 | (rgb & 0xFFFFFF);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Vec3d cam, double x0, double z0, double x1, double z1,
                             double yLow, double yHigh, int low, int high) {
        float ax = (float) (x0 - cam.x), az = (float) (z0 - cam.z), bx = (float) (x1 - cam.x), bz = (float) (z1 - cam.z);
        float lo = (float) (yLow - cam.y), hi = (float) (yHigh - cam.y);
        Compat.vertex(vc, m, ax, lo, az, low);
        Compat.vertex(vc, m, bx, lo, bz, low);
        Compat.vertex(vc, m, bx, hi, bz, high);
        Compat.vertex(vc, m, ax, hi, az, high);
    }
}
