package com.hideandseek.compat;

import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.*;
import net.minecraft.util.Identifier;
import org.joml.Matrix4f;

import java.util.UUID;
import java.util.function.Consumer;

/** Version glue for Minecraft 1.20 - 1.20.1. */
public final class Compat {
    private Compat() { }

    public static Identifier id(String path) {
        return new Identifier("hideandseek", path);
    }

    public static UUID sessionUuid(MinecraftClient mc) {
        return mc.getSession().getProfile().getId();
    }

    public static void registerHud(Consumer<DrawContext> renderer) {
        HudRenderCallback.EVENT.register((ctx, tickDelta) -> renderer.accept(ctx));
    }

    public static void registerWorldRender(com.hideandseek.WorldDraw draw) {
        net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents.AFTER_ENTITIES.register(ctx -> {
            if (ctx.matrixStack() != null && ctx.consumers() != null)
                draw.draw(ctx.matrixStack(), ctx.consumers(), ctx.camera(), ctx.tickDelta());
        });
    }

    /** One position+color vertex into a world render layer (1.21 dropped VertexConsumer.next()). */
    public static void vertex(VertexConsumer vc, Matrix4f m, float x, float y, float z, int argb) {
        vc.vertex(m, x, y, z).color(argb >> 16 & 255, argb >> 8 & 255, argb & 255, argb >>> 24).next();
    }

    /** Submits position+color triangles (shader and blend state are set by the caller). */
    public static void triangles(Matrix4f m, float[] xy, int count, float r, float g, float b, float a) {
        BufferBuilder buf = Tessellator.getInstance().getBuffer();
        buf.begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_COLOR);
        for (int i = 0; i + 1 < count; i += 2) buf.vertex(m, xy[i], xy[i + 1], 0).color(r, g, b, a).next();
        BufferRenderer.drawWithGlobalProgram(buf.end());
    }

    /** Submits position+texture+color triangles: xyuv holds x,y,u,v per vertex (shader, texture, blend set by the caller). */
    public static void texturedTriangles(Matrix4f m, float[] xyuv, int count, float r, float g, float b, float a) {
        BufferBuilder buf = Tessellator.getInstance().getBuffer();
        buf.begin(VertexFormat.DrawMode.TRIANGLES, VertexFormats.POSITION_TEXTURE_COLOR);
        for (int i = 0; i + 3 < count; i += 4) buf.vertex(m, xyuv[i], xyuv[i + 1], 0).texture(xyuv[i + 2], xyuv[i + 3]).color(r, g, b, a).next();
        BufferRenderer.drawWithGlobalProgram(buf.end());
    }

    /** Adds an entity that only exists on this client (decoys, props). */
    public static void addClientEntity(net.minecraft.client.world.ClientWorld world, net.minecraft.entity.Entity entity) {
        world.addEntity(entity.getId(), entity);
    }

    public static long windowHandle(MinecraftClient mc) {
        return mc.getWindow().getHandle();
    }
}
