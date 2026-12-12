package com.hideandseek.ui;

import com.hideandseek.game.*;
import com.hideandseek.net.Msg;
import com.hideandseek.net.Session;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.Map;

/** Pick a taunt sound. It plays at your position for everyone with the mod. */
public class TauntScreen extends com.hideandseek.compat.CompatScreen {
    public TauntScreen() {
        super(Text.literal("Taunt"));
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    protected void init() {
        int bw = 110, bh = 20, gap = 4;
        int x0 = width / 2 - bw - gap / 2, y0 = height / 2 - 2 * (bh + gap);
        for (int i = 0; i < Taunts.COUNT; i++) {
            final int idx = i;
            int x = x0 + (i % 2) * (bw + gap), y = y0 + (i / 2) * (bh + gap);
            ButtonWidget b = ButtonWidget.builder(Text.literal((i + 1) + ". " + Taunts.NAMES[i]), btn -> taunt(idx))
                    .dimensions(x, y, bw, bh).build();
            b.active = canTaunt();
            addDrawableChild(b);
        }
    }

    public static boolean canTaunt() {
        Session s = Session.get();
        if (s == null) return false;
        GameState st = s.state;
        PlayerEntry me = st.player(s.selfId);
        return me != null && me.role == Role.HIDER && !me.found && st.phase == Phase.SEEK;
    }

    private void taunt(int idx) {
        Session s = Session.get();
        if (s == null || client == null || client.player == null || !canTaunt()) return;
        ClientGame.lastTauntSent = System.currentTimeMillis();
        s.request(Msg.TAUNT_REQ, Map.of("s", idx, "x", client.player.getX(), "y", client.player.getY(), "z", client.player.getZ()));
        close();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        int n = keyCode - org.lwjgl.glfw.GLFW.GLFW_KEY_1;
        if (n >= 0 && n < Taunts.COUNT) {
            taunt(n);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        Session s = Session.get();
        String msg = canTaunt() ? "Choose a taunt. Everyone nearby will hear it at your position!"
                : "Taunts are only available to hiders during the seek phase.";
        ctx.drawCenteredTextWithShadow(textRenderer, msg, width / 2, height / 2 - 70, 0xFFFFFFFF);
    }
}
