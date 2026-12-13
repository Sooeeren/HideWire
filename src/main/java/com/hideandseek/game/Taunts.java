package com.hideandseek.game;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;

public final class Taunts {
    public static final String[] NAMES = {"Meow", "Cluck", "Oink", "Goat scream", "Villager", "Firework", "Teleport", "Bell",
            "Burp", "Wolf howl", "Creeper hiss", "Ghast", "Anvil", "Prop sound"};
    /** The taunt that makes your disguise's own noise (a pig oinks, a dragon growls, a barrel clunks). */
    public static final int PROP = 13;
    public static final int COUNT = NAMES.length;
    /** How loud each taunt is: 1 quiet, 2 medium, 3 loud. Louder carries further, scores more and waits longer. */
    public static final int[] TIER = {1, 1, 1, 3, 2, 3, 2, 3, 1, 2, 2, 3, 3, 2};

    public static int tier(int i) {
        return TIER[Math.floorMod(i, COUNT)];
    }

    /** Cooldown per taunt, in ms. */
    public static long cooldownMs(int i) {
        return switch (tier(i)) {
            case 1 -> 8_000;
            case 2 -> 20_000;
            default -> 40_000;
        };
    }

    /** Points multiplier for the distance to the nearest seeker. */
    public static int closeness(double seekerDist) {
        return seekerDist < 12 ? 4 : seekerDist < 25 ? 3 : seekerDist < 50 ? 2 : 1;
    }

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
            case 8 -> SoundEvents.ENTITY_PLAYER_BURP;
            case 9 -> SoundEvents.ENTITY_WOLF_HOWL;
            case 10 -> SoundEvents.ENTITY_CREEPER_PRIMED;
            case 11 -> SoundEvents.ENTITY_GHAST_SCREAM;
            case 12 -> SoundEvents.BLOCK_ANVIL_LAND;
            case PROP -> SoundEvents.ENTITY_ITEM_PICKUP; // not disguised: a small pop
            default -> SoundEvents.BLOCK_BELL_USE;
        };
    }

    /** Plays the taunt positionally at the hider's location: loud enough to be heard ~64 blocks away. */
    public static void play(int i, double x, double y, double z) {
        play(i, x, y, z, null);
    }

    /** disguise: the hider's prop (for the Prop sound taunt), or null. */
    public static void play(int i, double x, double y, double z, String disguise) {
        ClientWorld w = MinecraftClient.getInstance().world;
        if (w == null) return;
        if (i == -2) { // someone is doing the wiring puzzle
            w.playSound(x, y, z, SoundEvents.BLOCK_NOTE_BLOCK_BIT.value(), SoundCategory.PLAYERS, 2.5f, 0.5f + w.random.nextFloat(), false);
            return;
        }
        if (i < 0) { // sonar ping
            w.playSound(x, y, z, SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), SoundCategory.PLAYERS, 3.0f, 1.8f, false);
            return;
        }
        float volume = switch (tier(i)) {
            case 1 -> 2.5f;
            case 2 -> 4.0f;
            default -> 7.0f;
        };
        SoundEvent snd = sound(i);
        if (Math.floorMod(i, COUNT) == PROP) {
            SoundEvent own = Props.soundOf(disguise);
            if (own != null) snd = own;
        }
        w.playSound(x, y, z, snd, SoundCategory.PLAYERS, volume, 1.0f, false);
        for (int k = 0; k < 8; k++) {
            w.addParticle(ParticleTypes.NOTE, x + (w.random.nextDouble() - 0.5) * 1.5, y + 2.0 + w.random.nextDouble(),
                    z + (w.random.nextDouble() - 0.5) * 1.5, w.random.nextDouble(), 0, 0);
        }
    }
}
