package com.hideandseek.ui;

import com.hideandseek.map.Geometry;
import com.hideandseek.map.TileStore;
import com.hideandseek.map.Zone;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;

import java.util.List;
import java.util.function.Function;

/** A pannable, zoomable top-down view of map tiles and zones. Used by the picker and the editor. */
public final class MapView {
    public int x, y, w, h;
    public double camX, camZ, zoom = 1;

    public void setBounds(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = Math.max(10, w);
        this.h = Math.max(10, h);
    }

    public double sx(double wx) {
        return x + w / 2.0 + (wx - camX) * zoom;
    }

    public double sy(double wz) {
        return y + h / 2.0 + (wz - camZ) * zoom;
    }

    public double wx(double sx) {
        return camX + (sx - x - w / 2.0) / zoom;
    }

    public double wz(double sy) {
        return camZ + (sy - y - h / 2.0) / zoom;
    }

    public boolean contains(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public void pan(double dx, double dy) {
        camX -= dx / zoom;
        camZ -= dy / zoom;
    }

    public void zoomAt(double mx, double my, double factor) {
        double wx = wx(mx), wz = wz(my);
        zoom = Math.max(0.03, Math.min(24, zoom * factor));
        camX = wx - (mx - x - w / 2.0) / zoom;
        camZ = wz - (my - y - h / 2.0) / zoom;
    }

    public void centerOn(double wx, double wz) {
        camX = wx;
        camZ = wz;
    }

    /** Zooms so that all zones are visible. Returns false if there is nothing to fit. */
    public boolean fit(List<Zone> zones) {
        double minX = Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (Zone z : zones) {
            for (int[] p : z.points) {
                minX = Math.min(minX, p[0]);
                maxX = Math.max(maxX, p[0]);
                minZ = Math.min(minZ, p[1]);
                maxZ = Math.max(maxZ, p[1]);
            }
        }
        if (minX == Double.MAX_VALUE) return false;
        camX = (minX + maxX) / 2;
        camZ = (minZ + maxZ) / 2;
        zoom = Math.max(0.03, Math.min(8, Math.min(w / (maxX - minX + 40), h / (maxZ - minZ + 40))));
        return true;
    }

    /** Background, grid and recorded tiles. Call between beginClip/endClip. */
    public void renderBase(DrawContext ctx, TileStore tiles) {
        ctx.fill(x, y, x + w, y + h, 0xFF15191E);
        renderGrid(ctx);
        if (tiles == null) return;
        tiles.uploadDirty();
        double x0 = wx(x), x1 = wx(x + w), z0 = wz(y), z1 = wz(y + h);
        int tx0 = (int) Math.floor(x0 / TileStore.SIZE), tx1 = (int) Math.floor(x1 / TileStore.SIZE);
        int tz0 = (int) Math.floor(z0 / TileStore.SIZE), tz1 = (int) Math.floor(z1 / TileStore.SIZE);
        ctx.getMatrices().push();
        ctx.getMatrices().translate(x + w / 2.0, y + h / 2.0, 0);
        ctx.getMatrices().scale((float) zoom, (float) zoom, 1);
        ctx.getMatrices().translate(-camX, -camZ, 0);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        for (long k : tiles.knownTiles().toArray(new Long[0])) {
            int tx = TileStore.keyX(k), tz = TileStore.keyZ(k);
            if (tx < tx0 || tx > tx1 || tz < tz0 || tz > tz1) continue;
            TileStore.Tile t = tiles.get(tx, tz, false);
            if (t == null) continue;
            ctx.drawTexture(t.id, tx * TileStore.SIZE, tz * TileStore.SIZE, 0f, 0f,
                    TileStore.SIZE, TileStore.SIZE, TileStore.SIZE, TileStore.SIZE);
        }
        RenderSystem.disableBlend();
        ctx.getMatrices().pop();
    }

    private void renderGrid(DrawContext ctx) {
        int[] steps = {16, 32, 64, 128, 256, 512, 1024, 2048, 4096};
        int step = steps[steps.length - 1];
        for (int s : steps) {
            if (s * zoom >= 48) {
                step = s;
                break;
            }
        }
        double startX = Math.floor(wx(x) / step) * step, startZ = Math.floor(wz(y) / step) * step;
        for (double gx = startX; gx <= wx(x + w); gx += step) {
            int px = (int) sx(gx);
            ctx.fill(px, y, px + 1, y + h, gx == 0 ? 0x55FFFFFF : 0x18FFFFFF);
        }
        for (double gz = startZ; gz <= wz(y + h); gz += step) {
            int py = (int) sy(gz);
            ctx.fill(x, py, x + w, py + 1, gz == 0 ? 0x55FFFFFF : 0x18FFFFFF);
        }
    }

    public void renderZone(DrawContext ctx, TextRenderer tr, Zone z, boolean highlight, boolean selected, String label) {
        int n = z.points.size();
        if (n == 0) return;
        float[] pts = new float[n * 2];
        for (int i = 0; i < n; i++) {
            pts[i * 2] = (float) sx(z.points.get(i)[0]);
            pts[i * 2 + 1] = (float) sy(z.points.get(i)[1]);
        }
        int rgb = z.color & 0xFFFFFF;
        if (n >= 3) {
            List<int[]> tris = Geometry.triangulate(z.points);
            float[] xy = new float[tris.size() * 6];
            int k = 0;
            for (int[] t : tris) {
                for (int v : t) {
                    xy[k++] = pts[v * 2];
                    xy[k++] = pts[v * 2 + 1];
                }
            }
            RenderUtil.triangles(ctx, xy, k, (highlight ? 0x80000000 : 0x48000000) | rgb);
        }
        int outline = selected ? 0xFFFFFFFF : (0xFF000000 | rgb);
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            if (n < 3 && j == 0) break;
            RenderUtil.line(ctx, pts[i * 2], pts[i * 2 + 1], pts[j * 2], pts[j * 2 + 1], selected ? 2.5f : 1.5f, outline);
        }
        if (label != null && n >= 3) {
            double[] c = Geometry.centroid(z.points);
            int cx = (int) sx(c[0]), cy = (int) sy(c[1]);
            ctx.drawCenteredTextWithShadow(tr, label, cx, cy - 4, 0xFFFFFFFF);
        }
    }

    /** The seek-phase split: a dashed gold line across the area and "Area 1" / "Area 2" labels. */
    public void renderSplit(DrawContext ctx, TextRenderer tr, Zone z) {
        double[] split = z.split();
        for (double[] sg : Geometry.cutSegments(z.points, split)) {
            float x1 = (float) sx(sg[0]), y1 = (float) sy(sg[1]), x2 = (float) sx(sg[2]), y2 = (float) sy(sg[3]);
            float len = (float) Math.hypot(x2 - x1, y2 - y1);
            int dashes = Math.max(1, (int) (len / 8));
            for (int i = 0; i < dashes; i += 2) {
                float a = (float) i / dashes, b = Math.min(1f, (float) (i + 1) / dashes);
                RenderUtil.line(ctx, x1 + (x2 - x1) * a, y1 + (y2 - y1) * a, x1 + (x2 - x1) * b, y1 + (y2 - y1) * b, 2.5f, 0xFFFFD54F);
            }
        }
        double[][] cs = new double[3][];
        for (int half = 1; half <= 2; half++) {
            List<double[]> part = Geometry.clipHalf(z.points, (int) split[0], split[1], half);
            if (part.size() >= 3) cs[half] = Geometry.centroidD(part);
        }
        // short labels when the halves are too close on screen for "Area 1" / "Area 2"
        boolean roomy = cs[1] == null || cs[2] == null
                || Math.hypot(sx(cs[1][0]) - sx(cs[2][0]), sy(cs[1][1]) - sy(cs[2][1])) > tr.getWidth("Area 1") + 10;
        for (int half = 1; half <= 2; half++) {
            if (cs[half] == null) continue;
            double[] c = cs[half];
            String t = roomy ? "Area " + half : String.valueOf(half);
            int cx = (int) sx(c[0]), cy = (int) sy(c[1]) + 10;
            ctx.fill(cx - tr.getWidth(t) / 2 - 3, cy - 2, cx + tr.getWidth(t) / 2 + 3, cy + 10, 0xA0000000);
            ctx.drawCenteredTextWithShadow(tr, t, cx, cy, 0xFFFFD54F);
        }
    }

    public void renderZones(DrawContext ctx, TextRenderer tr, List<Zone> zones, int highlightId, int selectedId,
                            Function<Zone, String> label) {
        for (Zone z : zones) {
            renderZone(ctx, tr, z, z.id == highlightId || z.id == selectedId, z.id == selectedId, label.apply(z));
        }
    }

    /** The local player as an arrow showing where they look. */
    public void renderSelf(DrawContext ctx) {
        ClientPlayerEntity p = MinecraftClient.getInstance().player;
        if (p == null) return;
        float px = (float) sx(p.getX()), py = (float) sy(p.getZ());
        if (!contains(px, py)) return;
        double yaw = Math.toRadians(p.getYaw());
        float fx = (float) -Math.sin(yaw), fy = (float) Math.cos(yaw);
        float rx = -fy, ry = fx;
        RenderUtil.triangle(ctx, px + fx * 8, py + fy * 8, px - fx * 4 + rx * 5, py - fy * 4 + ry * 5,
                px - fx * 4 - rx * 5, py - fy * 4 - ry * 5, 0xFFFFFFFF);
        RenderUtil.circle(ctx, px, py, 2, 0xFFE53935);
    }

    /** Another player: a colored dot with a dark edge and their name above it. */
    public void renderMarker(DrawContext ctx, TextRenderer tr, double wx, double wz, String name, int color) {
        float px = (float) sx(wx), py = (float) sy(wz);
        if (!contains(px, py)) return;
        RenderUtil.circle(ctx, px, py, 5, 0xFF000000);
        RenderUtil.circle(ctx, px, py, 3.8f, color);
        int w = tr.getWidth(name);
        ctx.fill((int) px - w / 2 - 2, (int) py - 17, (int) px + w / 2 + 2, (int) py - 7, 0xA0000000);
        ctx.drawCenteredTextWithShadow(tr, name, (int) px, (int) py - 16, color);
    }

    public void beginClip(DrawContext ctx) {
        ctx.enableScissor(x, y, x + w, y + h);
    }

    public void endClip(DrawContext ctx) {
        ctx.disableScissor();
    }

    /** Index of the topmost zone under a screen point, or null. */
    public Zone zoneAt(List<Zone> zones, double mx, double my) {
        double wx = wx(mx), wz = wz(my);
        for (int i = zones.size() - 1; i >= 0; i--) {
            Zone z = zones.get(i);
            if (z.points.size() >= 3 && Geometry.contains(z.points, wx, wz)) return z;
        }
        return null;
    }
}
