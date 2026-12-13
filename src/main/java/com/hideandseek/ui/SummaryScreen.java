package com.hideandseek.ui;

import com.hideandseek.game.SessionScores;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.List;

/** Shown when you leave a room you played in: everyone's score and stats for the session. */
public class SummaryScreen extends com.hideandseek.compat.CompatScreen {
    private final String room;
    private final List<SessionScores.Line> lines;

    public SummaryScreen(String room, List<SessionScores.Line> lines) {
        super(Text.literal("Session summary"));
        this.room = room;
        this.lines = lines;
    }

    @Override
    protected void init() {
        addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> close()).dimensions(width / 2 - 75, height - 28, 150, 20).build());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(textRenderer, "Session summary: room " + room, width / 2, 12, 0xFFFFD54F);
        String[] head = {"#", "Player", "Points", "Rounds", "Survived", "Hidden", "Finds", "Taunts", "Ball hits", "Coins", "Tasks"};
        int[] col = {0, 18, 110, 152, 196, 246, 296, 334, 378, 428, 468};
        int total = 500, x0 = width / 2 - total / 2, y = 34;
        for (int i = 0; i < head.length; i++) ctx.drawTextWithShadow(textRenderer, head[i], x0 + col[i], y, 0xFFAAAAAA);
        y += 14;
        int rank = 1;
        for (SessionScores.Line l : lines) {
            if (y > height - 40) break;
            var s = l.stats;
            String hit = s.throwsMade > 0 ? s.hits + "/" + s.throwsMade : "-";
            String[] row = {String.valueOf(rank), l.name, String.valueOf(l.score), String.valueOf(s.rounds),
                    String.valueOf(s.roundsSurvived), RenderUtil.time(s.survivedMs), String.valueOf(s.finds), String.valueOf(s.taunts),
                    hit, String.valueOf(s.coins), String.valueOf(s.tasks)};
            int color = rank == 1 ? 0xFFFFD54F : 0xFFFFFFFF;
            for (int i = 0; i < row.length; i++) ctx.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(row[i], (i + 1 < col.length ? col[i + 1] - col[i] : 40) - 4), x0 + col[i], y, color);
            y += 12;
            rank++;
        }
        ctx.drawCenteredTextWithShadow(textRenderer, "Saved in config/hideandseek/scores/", width / 2, height - 40, 0xFF777777);
    }
}
