package com.hideandseek.mixin;

import com.hideandseek.game.SeekerGlow;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Draws the glowing outline around seekers (client-side only). */
@Mixin(MinecraftClient.class)
public abstract class MinecraftClientMixin {
    @Inject(method = "hasOutline", at = @At("HEAD"), cancellable = true)
    private void hideandseek$seekerOutline(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (SeekerGlow.shouldGlow(entity)) cir.setReturnValue(true);
    }
}
