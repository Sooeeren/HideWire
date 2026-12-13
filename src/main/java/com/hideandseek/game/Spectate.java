package com.hideandseek.game;

import com.hideandseek.net.Session;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * Found players (and spectators) are out of the round: they see every hider outlined and can watch any player
 * with the arrow keys (left/right = next player, down = back to yourself).
 */
public final class Spectate {
    private static int index = -1;
    private static boolean wasLeft, wasRight, wasDown;

    private Spectate() { }

    /** Is the local player out, and allowed to spectate? */
    public static boolean active() {
        Session s = Session.get();
        if (s == null || !s.state.settings.spectate) return false;
        GameState st = s.state;
        if (st.phase != Phase.HIDE && st.phase != Phase.SEEK) return false;
        PlayerEntry me = st.player(s.selfId);
        if (me == null) return false;
        return me.role == Role.SPECTATOR || (me.role == Role.HIDER && me.found)
                || (st.settings.mode == Settings.Mode.TEAMS && me.found);
    }

    /** Spectators see every hider still hiding outlined. */
    public static boolean outline(Entity entity) {
        if (!(entity instanceof PlayerEntity pl) || entity instanceof DecoyEntity || !active()) return false;
        Session s = Session.get();
        PlayerEntry p = s.state.playerFor(pl.getUuid(), pl.getGameProfile().getName());
        return p != null && !p.found && (p.role == Role.HIDER || s.state.settings.mode == Settings.Mode.TEAMS);
    }

    public static void tick(MinecraftClient mc) {
        if (mc.player == null || mc.world == null) return;
        if (!active()) {
            if (index >= 0) {
                index = -1;
                if (mc.getCameraEntity() != mc.player) mc.setCameraEntity(mc.player);
            }
            return;
        }
        if (mc.currentScreen != null) return;
        long win = com.hideandseek.compat.Compat.windowHandle(mc);
        boolean left = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT) == GLFW.GLFW_PRESS;
        boolean right = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT) == GLFW.GLFW_PRESS;
        boolean down = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_DOWN) == GLFW.GLFW_PRESS;
        List<PlayerEntity> targets = new ArrayList<>();
        Session s = Session.get();
        for (PlayerEntity pl : mc.world.getPlayers()) {
            if (pl == mc.player || pl instanceof DecoyEntity) continue;
            PlayerEntry p = s.state.playerFor(pl.getUuid(), pl.getGameProfile().getName());
            if (p != null && p.role != Role.SPECTATOR) targets.add(pl);
        }
        if (targets.isEmpty()) {
            index = -1;
        } else if (left && !wasLeft) {
            index = index <= 0 ? targets.size() - 1 : index - 1;
        } else if (right && !wasRight) {
            index = index + 1 >= targets.size() ? 0 : index + 1;
        }
        if (down && !wasDown) index = -1;
        wasLeft = left;
        wasRight = right;
        wasDown = down;
        Entity want = index >= 0 && index < targets.size() ? targets.get(index) : mc.player;
        if (mc.getCameraEntity() != want) mc.setCameraEntity(want);
    }

    /** Who we're watching, for the HUD (null = ourselves). */
    public static String watching(MinecraftClient mc) {
        Entity cam = mc.getCameraEntity();
        return cam instanceof PlayerEntity pl && cam != mc.player ? pl.getGameProfile().getName() : null;
    }
}
