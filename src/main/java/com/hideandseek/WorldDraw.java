package com.hideandseek;

import net.minecraft.client.render.Camera;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;

/** Something drawn in the 3D world each frame (registered through Compat, which hides the version differences). */
@FunctionalInterface
public interface WorldDraw {
    void draw(MatrixStack matrices, VertexConsumerProvider consumers, Camera camera, float tickDelta);
}
