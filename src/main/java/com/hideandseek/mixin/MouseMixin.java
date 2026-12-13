package com.hideandseek.mixin;

import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Dev switch -Dhideandseek.nograb=true: test clients never capture the mouse cursor. */
@Mixin(Mouse.class)
public abstract class MouseMixin {
    private static final boolean NO_GRAB = Boolean.getBoolean("hideandseek.nograb");

    @Inject(method = "lockCursor", at = @At("HEAD"), cancellable = true)
    private void hideandseek$noGrab(CallbackInfo ci) {
        if (NO_GRAB) ci.cancel();
    }
}
