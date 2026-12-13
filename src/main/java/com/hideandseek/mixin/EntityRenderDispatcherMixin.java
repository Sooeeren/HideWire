package com.hideandseek.mixin;

import com.hideandseek.game.PowerupClient;
import com.hideandseek.game.Props;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Ghost powerup (not drawn at all for seekers) and prop hunt disguises (drawn as a block or animal instead). */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void hideandseek$ghost(Entity entity, Frustum frustum, double x, double y, double z, CallbackInfoReturnable<Boolean> cir) {
        if (PowerupClient.hiddenGhost(entity)) cir.setReturnValue(false);
        else if (Props.alwaysRender(entity)) cir.setReturnValue(true); // a dragon is bigger than the player's hitbox
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void hideandseek$disguise(Entity entity, double x, double y, double z, float yaw, float tickDelta,
                                      MatrixStack matrices, VertexConsumerProvider consumers, int light, CallbackInfo ci) {
        if (Props.renderInstead(entity, x, y, z, yaw, tickDelta, matrices, consumers, light)) ci.cancel();
    }
}
