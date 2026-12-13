package com.hideandseek.ui;

import com.hideandseek.game.*;
import com.hideandseek.net.Msg;
import com.hideandseek.net.Session;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

import java.util.Map;

/**
 * Taunt wheel: point the mouse at a taunt and click (or press 1-8). Each taunt has its own cooldown;
 * louder ones carry further and score more points, more so when a seeker is close.
 */
public class TauntScreen extends com.hideandseek.compat.CompatScreen {
    /** When each taunt was last used by us (wall clock), for the cooldown rings. */
    private static final long[] LAST = new long[Taunts.COUNT];
    private int hovered = -1;

    public TauntScreen() {
        super(Text.literal("Taunt"));
    }

    public static void resetCooldowns() {
        java.util.Arrays.fill(LAST, 0);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    public static boolean canTaunt() {
        Session s = Session.get();
        if (s == null) return false;
        GameState st = s.state;
        PlayerEntry me = st.player(s.selfId);
        return me != null && me.role == Role.HIDER && !me.found && st.phase == Phase.SEEK;
    }

    private static long left(int i) {
        return Math.max(0, Taunts.cooldownMs(i) - (System.currentTimeMillis() - LAST[i]));
    }

    private void taunt(int idx) {
        Session s = Session.get();
        if (s == null || client == null || client.player == null || !canTaunt()) return;
        if (left(idx) > 0) {
            Hud.toast(Taunts.NAMES[idx] + " is ready in " + (left(idx) / 1000 + 1) + "s", 0xFF888888);
            return;
        }
        LAST[idx] = System.currentTimeMillis();
        ClientGame.lastTauntSent = System.currentTimeMillis();
        s.request(Msg.TAUNT_REQ, Map.of("s", idx)); // the host plays it where it last saw us
        close();
    }

    private float radius() {
        return Math.min(width, height) * 0.30f;
    }

    private int sliceAt(double mx, double my) {
        double dx = mx - width / 2.0, dy = my - height / 2.0;
        double r = Math.hypot(dx, dy);
        if (r < radius() * 0.28 || r > radius() * 1.15) return -1;
        double a = Math.atan2(dx, -dy); // 0 = up, clockwise
        if (a < 0) a += Math.PI * 2;
        double step = Math.PI * 2 / Taunts.COUNT;
        return (int) ((a + step / 2) / step) % Taunts.COUNT;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int i = sliceAt(mx, my);
        if (i >= 0) {
            taunt(i);
            return true;
        }
        return super.mouseClicked(mx, my, button);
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
        hovered = sliceAt(mouseX, mouseY);
        float cx = width / 2f, cy = height / 2f, r = radius();
        double step = Math.PI * 2 / Taunts.COUNT;
        Session s = Session.get();
        boolean points = s != null && s.state.settings.tauntPoints;
        for (int i = 0; i < Taunts.COUNT; i++) {
            float a0 = (float) Math.toDegrees(i * step - step / 2) + 1, a1 = (float) Math.toDegrees(i * step + step / 2) - 1;
            long left = left(i);
            int tier = Taunts.tier(i);
            int base = tier == 1 ? 0x4CAF50 : tier == 2 ? 0xFFB300 : 0xE53935;
            int alpha = left > 0 ? 0x50 : i == hovered ? 0xE0 : 0xA0;
            // slice angles (degrees) are measured from "up", clockwise, like sliceAt
            RenderUtil.slice(ctx, cx, cy, r, a0, a1, alpha << 24 | base);
            if (left > 0) { // cooldown: a dark wedge that shrinks as it recharges
                float frac = left / (float) Taunts.cooldownMs(i);
                RenderUtil.slice(ctx, cx, cy, r, a0, a0 + (a1 - a0) * frac, 0x90000000);
            }
            double mid = i * step;
            // inside the slice: the number and the cooldown or loudness
            int tx = (int) (cx + Math.sin(mid) * r * 0.66), ty = (int) (cy - Math.cos(mid) * r * 0.66);
            String sub = left > 0 ? (left / 1000 + 1) + "s" : "♪".repeat(tier);
            ctx.drawCenteredTextWithShadow(textRenderer, i < 9 ? String.valueOf(i + 1) : "", tx, ty - 8, 0xFFFFFFFF);
            ctx.drawCenteredTextWithShadow(textRenderer, sub, tx, ty + 2, left > 0 ? 0xFFAAAAAA : 0xFFFFE082);
            // outside the wheel: the name, like numbers on a clock
            double sx = Math.sin(mid), sy = -Math.cos(mid);
            int lx = (int) (cx + sx * (r + 8)), ly = (int) (cy + sy * (r + 8)) - 4;
            String name = Taunts.NAMES[i] + (points ? " +" + tier : "");
            int col = i == hovered ? 0xFFFFFF55 : 0xFFFFFFFF;
            if (sx > 0.2) ctx.drawTextWithShadow(textRenderer, name, lx, ly, col);
            else if (sx < -0.2) ctx.drawTextWithShadow(textRenderer, name, lx - textRenderer.getWidth(name), ly, col);
            else ctx.drawCenteredTextWithShadow(textRenderer, name, lx, sy < 0 ? ly - 4 : ly + 4, col);
        }
        RenderUtil.circle(ctx, cx, cy, r * 0.28f, 0xC0101010);
        String msg = canTaunt() ? "Taunt!" : "Hiders only";
        ctx.drawCenteredTextWithShadow(textRenderer, msg, (int) cx, (int) cy - 4, 0xFFCE93D8);
        String help = points ? "Louder taunts score more, x2-x4 near a seeker." : "Everyone nearby hears it where you are.";
        ctx.drawCenteredTextWithShadow(textRenderer, help, width / 2, height - 20, 0xFFAAAAAA);
    }
}
