package com.hideandseek.ui;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.*;
import org.joml.Matrix4f;

/** Small immediate-mode helpers for triangles, lines and circles in GUI space. */
public final class RenderUtil {
    private RenderUtil() { }

    /** Draws triangles: xy holds x0,y0,x1,y1,x2,y2 for each triangle. Color is ARGB. */
    public static void triangles(DrawContext ctx, float[] xy, int count, int argb) {
        if (count < 6) return;
        ctx.draw();
        Matrix4f m = ctx.getMatrices().peek().getPositionMatrix();
        float a = (argb >>> 24) / 255f, r = (argb >> 16 & 255) / 255f, g = (argb >> 8 & 255) / 255f, b = (argb & 255) / 255f;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionColorProgram);
        com.hideandseek.compat.Compat.triangles(m, xy, count - count % 6, r, g, b, a);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    /** Draws textured triangles: xyuv holds x, y, u, v for each vertex. Color is an ARGB tint. */
    public static void texturedTriangles(DrawContext ctx, net.minecraft.util.Identifier texture, float[] xyuv, int count, int argb) {
        if (count < 12) return;
        ctx.draw();
        Matrix4f m = ctx.getMatrices().peek().getPositionMatrix();
        float a = (argb >>> 24) / 255f, r = (argb >> 16 & 255) / 255f, g = (argb >> 8 & 255) / 255f, b = (argb & 255) / 255f;
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.setShader(GameRenderer::getPositionTexColorProgram);
        com.hideandseek.compat.Compat.texturedTriangles(m, xyuv, count - count % 12, r, g, b, a);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    public static void triangle(DrawContext ctx, float x0, float y0, float x1, float y1, float x2, float y2, int argb) {
        triangles(ctx, new float[]{x0, y0, x1, y1, x2, y2}, 6, argb);
    }

    public static void line(DrawContext ctx, float x1, float y1, float x2, float y2, float width, int argb) {
        float dx = x2 - x1, dy = y2 - y1;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 0.001f) return;
        float nx = -dy / len * width / 2, ny = dx / len * width / 2;
        triangles(ctx, new float[]{
                x1 + nx, y1 + ny, x2 + nx, y2 + ny, x2 - nx, y2 - ny,
                x1 + nx, y1 + ny, x2 - nx, y2 - ny, x1 - nx, y1 - ny}, 12, argb);
    }

    /** Pie slice between two angles (degrees, clockwise from 12 o'clock). */
    public static void slice(DrawContext ctx, float cx, float cy, float r, float a0, float a1, int argb) {
        int segs = Math.max(2, (int) Math.ceil((a1 - a0) / 4f));
        float[] xy = new float[segs * 6];
        for (int i = 0; i < segs; i++) {
            double s0 = Math.toRadians(a0 + (a1 - a0) * i / segs);
            double s1 = Math.toRadians(a0 + (a1 - a0) * (i + 1) / segs);
            xy[i * 6] = cx;
            xy[i * 6 + 1] = cy;
            xy[i * 6 + 2] = cx + (float) (r * Math.sin(s0));
            xy[i * 6 + 3] = cy - (float) (r * Math.cos(s0));
            xy[i * 6 + 4] = cx + (float) (r * Math.sin(s1));
            xy[i * 6 + 5] = cy - (float) (r * Math.cos(s1));
        }
        triangles(ctx, xy, xy.length, argb);
    }

    public static void circle(DrawContext ctx, float cx, float cy, float r, int argb) {
        slice(ctx, cx, cy, r, 0, 360, argb);
    }

    public static void ring(DrawContext ctx, float cx, float cy, float r, float width, int argb) {
        int segs = 72;
        for (int i = 0; i < segs; i++) {
            double s0 = Math.toRadians(360.0 * i / segs), s1 = Math.toRadians(360.0 * (i + 1) / segs);
            line(ctx, cx + (float) (r * Math.sin(s0)), cy - (float) (r * Math.cos(s0)),
                    cx + (float) (r * Math.sin(s1)), cy - (float) (r * Math.cos(s1)), width, argb);
        }
    }

    /** Arrow character pointing from the player's view towards a world position. */
    public static String arrow(double px, double pz, float yaw, double tx, double tz) {
        double targetYaw = Math.toDegrees(Math.atan2(-(tx - px), tz - pz));
        double rel = net.minecraft.util.math.MathHelper.wrapDegrees(targetYaw - yaw);
        String[] arrows = {"\u2191", "\u2197", "\u2192", "\u2198", "\u2193", "\u2199", "\u2190", "\u2196"};
        int idx = (int) Math.floorMod(Math.round(rel / 45.0), 8);
        return arrows[idx];
    }

    public static String time(long ms) {
        long s = Math.max(0, (ms + 999) / 1000);
        return String.format("%d:%02d", s / 60, s % 60);
    }
}
