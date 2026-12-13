package com.hideandseek.ui;

import com.hideandseek.game.ClientEvents;
import com.hideandseek.net.Msg;
import com.hideandseek.net.Session;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;

import java.util.*;

/**
 * Wiring puzzle: connect each wire on the left to the same color on the right. It covers the whole screen,
 * so you can't see what's happening around you, and it makes noise where you are while it's open.
 */
public class PuzzleScreen extends com.hideandseek.compat.CompatScreen {
    private static final int[] COLORS = {0xFFE53935, 0xFF1E88E5, 0xFFFDD835, 0xFFD81B60};
    private final int[] right = {0, 1, 2, 3};
    private final boolean[] done = new boolean[4];
    private int dragging = -1;
    private int ticks;

    public PuzzleScreen() {
        super(Text.literal("Wiring"));
        List<Integer> l = new ArrayList<>(List.of(0, 1, 2, 3));
        do Collections.shuffle(l); while (l.equals(List.of(0, 1, 2, 3)));
        for (int i = 0; i < 4; i++) right[i] = l.get(i);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private int top() {
        return height / 2 - 70;
    }

    private int leftX() {
        return width / 2 - 110;
    }

    private int rightX() {
        return width / 2 + 110;
    }

    private int rowY(int i) {
        return top() + 20 + i * 36;
    }

    @Override
    public void tick() {
        super.tick();
        if (ticks++ % 40 == 0) {
            Session s = Session.get();
            if (s != null) s.request(Msg.PUZZLE, Map.of("state", "open"));
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        for (int i = 0; i < 4; i++) {
            if (!done[i] && Math.abs(mx - leftX()) < 14 && Math.abs(my - rowY(i)) < 12) {
                dragging = i;
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging >= 0) {
            for (int j = 0; j < 4; j++) {
                if (Math.abs(mx - rightX()) < 16 && Math.abs(my - rowY(j)) < 14 && right[j] == dragging) {
                    done[dragging] = true;
                    ClientEvents.ui(SoundEvents.BLOCK_LEVER_CLICK, 1.4f);
                }
            }
            dragging = -1;
            boolean all = true;
            for (boolean d : done) all &= d;
            if (all) finish();
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    private void finish() {
        Session s = Session.get();
        if (s != null) s.request(Msg.PUZZLE, Map.of("state", "done"));
        ClientEvents.ui(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1.5f);
        close();
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        ctx.fill(0, 0, width, height, 0xFF101418); // fully covers the world: no peeking while wiring
        ctx.drawCenteredTextWithShadow(textRenderer, "Connect the wires (drag from left to the same color on the right)", width / 2, top() - 14, 0xFFFFFFFF);
        ctx.drawCenteredTextWithShadow(textRenderer, "Everyone nearby can hear you while this is open. Esc to stop.", width / 2, top() + 160, 0xFFAAAAAA);
        for (int i = 0; i < 4; i++) {
            ctx.fill(leftX() - 12, rowY(i) - 8, leftX() + 4, rowY(i) + 8, COLORS[i]);
            int j = 0;
            for (int k = 0; k < 4; k++) if (right[k] == i) j = k;
            ctx.fill(rightX() - 4, rowY(j) - 8, rightX() + 12, rowY(j) + 8, COLORS[i]);
            if (done[i]) RenderUtil.line(ctx, leftX() + 4, rowY(i), rightX() - 4, rowY(j), 4, COLORS[i]);
        }
        if (dragging >= 0) RenderUtil.line(ctx, leftX() + 4, rowY(dragging), mouseX, mouseY, 4, COLORS[dragging]);
        super.render(ctx, mouseX, mouseY, delta);
    }
}
