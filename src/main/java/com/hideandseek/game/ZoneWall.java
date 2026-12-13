package com.hideandseek.game;

import com.hideandseek.compat.Compat;
import com.hideandseek.map.Geometry;
import com.hideandseek.map.Zone;
import com.hideandseek.net.Session;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

/**
 * A see-through storm-wall along the edge of the play area, drawn in the world (translucent, both sides
 * visible), so the border is easy to see from a distance.
 * Brightest around foot level and fading upwards, with a slow shimmer and vertical rib lines. During the
 * split stage the cut through the area gets a fainter gold wall too.
 */
public final class ZoneWall {
    private static final double VIEW = 110;       // how far away wall pieces are drawn
    private static final double STEP = 1.5;       // column width along the edge
    private static final int RIB_EVERY = 4;       // a bright rib every N blocks

    private ZoneWall() { }

    public static void render(MatrixStack m, VertexConsumerProvider consumers, Camera camera, float tickDelta) {
        Session s = Session.get();
        MinecraftClient mc = MinecraftClient.getInstance();
        if (s == null || mc.player == null || ClientGame.seekerBlind) return;
        GameState st = s.state;
        if (st.phase != Phase.GATHER && st.phase != Phase.HIDE && st.phase != Phase.SEEK) return;
        Zone z = st.zone();
        if (z == null || z.points.size() < 3) return;

        Vec3d cam = camera.getPos();
        double feet = mc.player.getY();
        double bottom = feet - 12, top = feet + 34;
        if (z.yMin != null) bottom = Math.max(bottom, z.yMin);
        if (z.yMax != null) top = Math.min(top, z.yMax + 2);
        if (top <= bottom) return;

        VertexConsumer vc = consumers.getBuffer(RenderLayer.getDebugQuads());
        Matrix4f mat = m.peek().getPositionMatrix();
        float time = (System.currentTimeMillis() % 600_000L) / 1000f;

        boolean danger = ClientGame.enforce && !ClientGame.inside;
        int rgb = danger ? 0xFF4040 : brighten(z.color);
        int n = z.points.size();
        for (int i = 0; i < n; i++) {
            int[] a = z.points.get(i), b = z.points.get((i + 1) % n);
            edge(vc, mat, cam, a[0], a[1], b[0], b[1], bottom, feet, top, rgb, 1f, time);
        }
        double[] c = st.shrinkCenter();
        if (c != null) { // the shrinking circle, as a red wall
            double r = st.shrinkRadius(s.hostNow());
            int segs = 64;
            for (int i = 0; i < segs; i++) {
                double a0 = Math.PI * 2 * i / segs, a1 = Math.PI * 2 * (i + 1) / segs;
                edge(vc, mat, cam, c[0] + Math.cos(a0) * r, c[1] + Math.sin(a0) * r, c[0] + Math.cos(a1) * r, c[1] + Math.sin(a1) * r,
                        bottom, feet, top, 0xFF5252, 0.8f, time);
            }
        }
        if (SeekStages.active(st, SeekStages.SPLIT)) {
            for (double[] sg : Geometry.cutSegments(z.points, z.split())) {
                edge(vc, mat, cam, sg[0], sg[1], sg[2], sg[3], bottom, feet, feet + 12, 0xFFC940, 0.45f, time);
            }
        }
    }

    /** Lighter version of the zone color so dark palette colors still glow. */
    private static int brighten(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        r = Math.min(255, r + (255 - r) / 3);
        g = Math.min(255, g + (255 - g) / 3);
        b = Math.min(255, b + (255 - b) / 3);
        return r << 16 | g << 8 | b;
    }

    /** Distance from (px,pz) to the segment a-b on the ground plane. */
    private static double segDist(double ax, double az, double bx, double bz, double px, double pz) {
        double dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz;
        double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (pz - az) * dz) / l2));
        return Math.hypot(ax + dx * t - px, az + dz * t - pz);
    }

    private static void edge(VertexConsumer vc, Matrix4f mat, Vec3d cam, double ax, double az, double bx, double bz,
                             double bottom, double feet, double top, int rgb, float strength, float time) {
        double dx = bx - ax, dz = bz - az, len = Math.hypot(dx, dz);
        if (len < 1e-3 || segDist(ax, az, bx, bz, cam.x, cam.z) > VIEW + 4) return;
        // the glow band: strongest around foot level, gone at the top
        double[] rowY = {bottom, Math.max(bottom, feet - 1), Math.min(top, feet + 7), top};
        float[] rowA = {0.30f, 0.34f, 0.16f, 0f};
        int cols = Math.max(1, (int) Math.ceil(len / STEP));
        for (int c = 0; c < cols; c++) {
            double t0 = len * c / cols, t1 = len * (c + 1) / cols;
            double x0 = ax + dx * t0 / len, z0 = az + dz * t0 / len, x1 = ax + dx * t1 / len, z1 = az + dz * t1 / len;
            double d = Math.hypot((x0 + x1) / 2 - cam.x, (z0 + z1) / 2 - cam.z);
            if (d > VIEW) continue;
            // fade out far away, and soften it right in front of you so it never blinds
            float fade = (float) (Math.min(1, Math.max(0.2, 1 - (d - 12) / (VIEW - 12))) * Math.min(1, Math.max(0.45, d / 6)))
                    * strength;
            float sh0 = shimmer(time, t0), sh1 = shimmer(time, t1);
            for (int r = 0; r < 3; r++) {
                if (rowY[r + 1] <= rowY[r]) continue;
                quad(vc, mat, cam, x0, z0, x1, z1, rowY[r], rowY[r + 1],
                        argb(rgb, rowA[r] * fade * sh0), argb(rgb, rowA[r] * fade * sh1),
                        argb(rgb, rowA[r + 1] * fade * sh1), argb(rgb, rowA[r + 1] * fade * sh0));
            }
            // bright line at the player's level
            int line = argb(0xFFFFFF, 0.55f * fade);
            quad(vc, mat, cam, x0, z0, x1, z1, feet + 0.05, feet + 0.17, line, line, line, line);
            // a bright rib every few blocks
            if (c == 0 || (int) (t0 / RIB_EVERY) != (int) (t1 / RIB_EVERY)) {
                double rt = c == 0 ? t0 : Math.floor(t1 / RIB_EVERY) * RIB_EVERY;
                double rx = ax + dx * rt / len, rz = az + dz * rt / len, w = 0.06;
                double ox = dx / len * w, oz = dz / len * w;
                int low = argb(0xFFFFFF, 0.35f * fade), high = argb(rgb, 0);
                quad(vc, mat, cam, rx - ox, rz - oz, rx + ox, rz + oz, rowY[1], rowY[3], low, low, high, high);
            }
        }
    }

    private static float shimmer(float time, double along) {
        return 0.75f + 0.25f * (float) Math.sin(time * 2.2 + along * 0.45);
    }

    private static int argb(int rgb, float a) {
        int alpha = Math.max(0, Math.min(255, (int) (a * 255)));
        return alpha << 24 | (rgb & 0xFFFFFF);
    }

    /** A vertical quad from (x0,z0) to (x1,z1), yLow..yHigh, (the layer has no back-face culling). Colors: bl, br, tr, tl. */
    private static void quad(VertexConsumer vc, Matrix4f m, Vec3d cam, double x0, double z0, double x1, double z1,
                             double yLow, double yHigh, int bl, int br, int tr, int tl) {
        float ax = (float) (x0 - cam.x), az = (float) (z0 - cam.z), bx = (float) (x1 - cam.x), bz = (float) (z1 - cam.z);
        float lo = (float) (yLow - cam.y), hi = (float) (yHigh - cam.y);
        Compat.vertex(vc, m, ax, lo, az, bl);
        Compat.vertex(vc, m, bx, lo, bz, br);
        Compat.vertex(vc, m, bx, hi, bz, tr);
        Compat.vertex(vc, m, ax, hi, az, tl);
    }
}
