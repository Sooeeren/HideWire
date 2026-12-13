package com.hideandseek.game;

import com.hideandseek.net.Session;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;

/** Seekers glow red for everyone with the mod, from the wheel result until the round ends. */
public final class SeekerGlow {
    public static final int COLOR = 0xFF3030;

    private SeekerGlow() { }

    /** Seekers glow red; from seek stage 4, sneaking hiders glow yellow. */
    public static boolean shouldGlow(Entity entity) {
        return isSeeker(entity) || (entity instanceof PlayerEntity pl && StageClient.sneakGlow(pl))
                || PowerupClient.xrayOutline(entity) || Spectate.outline(entity);
    }

    public static int colorFor(Entity entity) {
        if (isSeeker(entity)) return COLOR;
        if (PowerupClient.xrayOutline(entity) || Spectate.outline(entity)) return 0x40C4FF;
        return StageClient.SNEAK_COLOR;
    }

    private static boolean isSeeker(Entity entity) {
        if (!(entity instanceof PlayerEntity player)) return false;
        Session s = Session.get();
        if (s == null || !s.state.seekersKnown()) return false;
        PlayerEntry p = s.state.playerFor(player.getUuid(), player.getGameProfile().getName());
        return p != null && p.role == Role.SEEKER;
    }
}
