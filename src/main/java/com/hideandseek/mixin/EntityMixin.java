package com.hideandseek.mixin;

import com.hideandseek.game.SeekerGlow;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Makes the seeker glow red instead of the default white/team color. */
@Mixin(Entity.class)
public abstract class EntityMixin {
    @Inject(method = "getTeamColorValue", at = @At("HEAD"), cancellable = true)
    private void hideandseek$seekerColor(CallbackInfoReturnable<Integer> cir) {
        if (SeekerGlow.shouldGlow((Entity) (Object) this)) cir.setReturnValue(SeekerGlow.colorFor((Entity) (Object) this));
    }
}
