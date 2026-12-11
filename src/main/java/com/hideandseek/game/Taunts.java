package com.hideandseek.game;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;

public final class Taunts {
    public static final String[] NAMES = {"Meow", "Cluck", "Oink", "Goat scream", "Villager", "Firework", "Teleport", "Bell"};
    public static final int COUNT = NAMES.length;

    private Taunts() { }

    public static SoundEvent sound(int i) {
        return switch (Math.floorMod(i, COUNT)) {
            case 0 -> SoundEvents.ENTITY_CAT_AMBIENT;
            case 1 -> SoundEvents.ENTITY_CHICKEN_AMBIENT;
            case 2 -> SoundEvents.ENTITY_PIG_AMBIENT;
            case 3 -> SoundEvents.ENTITY_GOAT_SCREAMING_AMBIENT;
            case 4 -> SoundEvents.ENTITY_VILLAGER_AMBIENT;
            case 5 -> SoundEvents.ENTITY_FIREWORK_ROCKET_LAUNCH;
            case 6 -> SoundEvents.ENTITY_ENDERMAN_TELEPORT;
            default -> SoundEvents.BLOCK_BELL_USE;
        };
    }

    /** Plays the taunt positionally at the hider's location: loud enough to be heard ~64 blocks away. */
    public static void play(int i, double x, double y, double z) {
        ClientWorld w = MinecraftClient.getInstance().world;
        if (w == null) return;
        w.playSound(x, y, z, sound(i), SoundCategory.PLAYERS, 4.0f, 1.0f, false);
        for (int k = 0; k < 8; k++) {
            w.addParticle(ParticleTypes.NOTE, x + (w.random.nextDouble() - 0.5) * 1.5, y + 2.0 + w.random.nextDouble(),
                    z + (w.random.nextDouble() - 0.5) * 1.5, w.random.nextDouble(), 0, 0);
        }
    }
}
