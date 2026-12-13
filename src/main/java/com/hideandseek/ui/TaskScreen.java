package com.hideandseek.ui;

import com.hideandseek.game.*;
import com.hideandseek.net.Session;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;

/** Tasks (J): what's going on right now, and the wiring puzzle. */
public class TaskScreen extends com.hideandseek.compat.CompatScreen {
    public TaskScreen() {
        super(Text.literal("Tasks"));
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private static boolean canPuzzle(Session s) {
        GameState st = s.state;
        PlayerEntry me = st.player(s.selfId);
        return st.settings.puzzle && st.phase == Phase.SEEK && me != null && me.role == Role.HIDER && !me.found;
    }

    @Override
    protected void init() {
        Session s = Session.get();
        if (s == null) return;
        ButtonWidget b = ButtonWidget.builder(Text.literal("🔌 Wiring puzzle (points + powerup)"),
                btn -> client.setScreen(new PuzzleScreen())).dimensions(width / 2 - 110, height - 52, 220, 20).build();
        b.active = canPuzzle(s);
        addDrawableChild(b);
    }

    /** One line per running task, for this screen and the HUD. */
    public static List<String> lines(Session s) {
        GameState st = s.state;
        List<String> out = new ArrayList<>();
        if (st.phase != Phase.SEEK) return out;
        long now = s.hostNow();
        PlayerEntry me = st.player(s.selfId);
        boolean hiding = me != null && me.role == Role.HIDER && !me.found;
        if (st.taskUntil > now && !st.beacons.isEmpty()) {
            String mine = hiding ? (me.taskDone ? " ✔ done" : " (" + TaskClient.visitedCount() + "/" + st.taskNeed + ")") : "";
            out.add("🚩 Checkpoints: reach " + st.taskNeed + "/" + st.beacons.size() + mine + "  " + RenderUtil.time(st.taskUntil - now));
        }
        if (st.capture != null) {
            PlayerEntry best = null;
            for (PlayerEntry p : st.players) if (p.capture > 0 && (best == null || p.capture > best.capture)) best = p;
            out.add("⭕ Capture zone" + (best != null ? ": " + best.name + " " + best.capture + "/20s" : "") + "  " + RenderUtil.time(st.captureUntil - now));
        }
        if (st.bounty != null) out.add("💰 Bounty: " + st.nameOf(st.bounty) + " (double points)");
        if (st.seekerBeacon != null) out.add("🔴 Seeker beacon: reach it for a sonar ping");
        if (!st.coinSpots.isEmpty() || st.settings.coins > 0) {
            StringBuilder sb = new StringBuilder("🪙 Coins left: " + st.coinSpots.size());
            for (PlayerEntry p : st.players) if (p.coins > 0) sb.append("  ").append(p.name).append(" ").append(p.coins);
            out.add(sb.toString());
        }
        return out;
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        Session s = Session.get();
        ctx.drawCenteredTextWithShadow(textRenderer, "Tasks", width / 2, 14, 0xFFFFFFFF);
        if (s == null) return;
        List<String> l = lines(s);
        if (l.isEmpty()) l = List.of("No tasks right now. They come with seek events (see the phase list).");
        for (int i = 0; i < l.size(); i++) ctx.drawCenteredTextWithShadow(textRenderer, l.get(i), width / 2, 40 + i * 14, 0xFFDDDDDD);
        if (!canPuzzle(s)) {
            ctx.drawCenteredTextWithShadow(textRenderer, s.state.settings.puzzle ? "The puzzle is for hiders during the seek phase."
                    : "The host turned the wiring puzzle off.", width / 2, height - 28, 0xFF888888);
        }
    }
}
