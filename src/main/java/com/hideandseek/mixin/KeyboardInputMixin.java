package com.hideandseek.mixin;

import com.hideandseek.game.ClientGame;
import net.minecraft.client.input.Input;
import net.minecraft.client.input.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Freezes the seeker's own movement while the others hide (client-side only). */
@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends Input {
    @Inject(method = "tick", at = @At("TAIL"))
    private void hideandseek$freezeSeeker(boolean slowDown, float slowDownFactor, CallbackInfo ci) {
        float f = com.hideandseek.game.PowerupClient.moveFactor();
        if (f < 1f) { // slow-seeker powerup
            this.movementForward *= f;
            this.movementSideways *= f;
        }
        if (!ClientGame.seekerBlind) return;
        this.movementForward = 0;
        this.movementSideways = 0;
        this.pressingForward = false;
        this.pressingBack = false;
        this.pressingLeft = false;
        this.pressingRight = false;
        this.jumping = false;
    }
}
