package com.hideandseek.ui;

import com.hideandseek.game.*;
import com.hideandseek.net.Msg;
import com.hideandseek.net.Session;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Your powerups (V): click one or press 1/2 to use it. Aimed ones go where you were looking. */
public class PowerupScreen extends com.hideandseek.compat.CompatScreen {
    public PowerupScreen() {
        super(Text.literal("Powerups"));
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private static List<String> items() {
        Session s = Session.get();
        if (s == null) return List.of();
        PlayerEntry me = s.state.player(s.selfId);
        return me == null ? List.of() : me.items;
    }

    @Override
    protected void init() {
        List<String> items = items();
        int bw = 220;
        for (int i = 0; i < items.size(); i++) {
            String id = items.get(i);
            final int idx = i;
            addDrawableChild(ButtonWidget.builder(Text.literal((i + 1) + ". " + Powerups.name(id)), b -> use(idx))
                    .dimensions(width / 2 - bw / 2, height / 2 - 20 + i * 24, bw, 20)
                    .tooltip(Tooltip.of(Text.literal(Powerups.describe(id)))).build());
        }
    }

    /** Uses powerup number idx (0-based), aiming from the player's eyes for the aimed ones. */
    public static void use(int idx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        Session s = Session.get();
        List<String> items = items();
        if (s == null || mc.player == null || idx < 0 || idx >= items.size()) return;
        String id = items.get(idx);
        Map<String, Object> body = new HashMap<>();
        body.put("item", id);
        if (Powerups.aimed(id)) {
            double range = Powerups.DECOY.equals(id) ? Powerups.DECOY_RANGE : Powerups.VENTRILOQUIST_RANGE;
            HitResult hit = mc.player.raycast(range, 1f, false);
            Vec3d at = hit.getPos();
            if (hit.getType() == HitResult.Type.MISS) {
                Hud.toast("Look at a block within " + (int) range + " blocks first.", 0xFF888888);
                return;
            }
            body.put("x", at.x);
            body.put("y", at.y);
            body.put("z", at.z);
            body.put("yaw", (double) mc.player.getYaw());
        }
        s.request(Msg.USE_ITEM, body);
        if (mc.currentScreen instanceof PowerupScreen) mc.setScreen(null);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        int n = keyCode - org.lwjgl.glfw.GLFW.GLFW_KEY_1;
        if (n >= 0 && n < Powerups.MAX_HELD) {
            use(n);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        List<String> items = items();
        ctx.drawCenteredTextWithShadow(textRenderer, items.isEmpty() ? "You have no powerups." : "Your powerups", width / 2, height / 2 - 40, 0xFFFFFFFF);
        for (int i = 0; i < items.size(); i++) {
            ctx.drawCenteredTextWithShadow(textRenderer, Powerups.describe(items.get(i)), width / 2, height / 2 + 2 + i * 24 + 12, 0xFFAAAAAA);
        }
    }
}
