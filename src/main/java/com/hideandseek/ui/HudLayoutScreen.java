package com.hideandseek.ui;

import com.hideandseek.HnsConfig;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/** Drag the HUD pieces where you want them. Right-click a piece to put it back. Saved per player. */
public class HudLayoutScreen extends com.hideandseek.compat.CompatScreen {
    private final Screen parent;
    private String dragging;
    private double grabX, grabY;
    private int startDx, startDy;

    public HudLayoutScreen(Screen parent) {
        super(Text.literal("Move HUD"));
        this.parent = parent;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    protected void init() {
        int bw = 100;
        addDrawableChild(ButtonWidget.builder(Text.literal("Reset all"), b -> HnsConfig.get().hudOffsets.clear())
                .dimensions(width / 2 - bw - 2, height - 28, bw, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> close())
                .dimensions(width / 2 + 2, height - 28, bw, 20).build());
    }

    private int[] rect(String id) {
        int[] r = HudLayout.baseRect(id, width, height), o = HudLayout.clamped(id, width, height);
        return new int[]{r[0] + o[0], r[1] + o[1], r[2], r[3]};
    }

    private String at(double mx, double my) {
        // last one wins, like drawing order
        String hit = null;
        for (HudLayout.Element e : HudLayout.ELEMENTS) {
            int[] r = rect(e.id());
            if (mx >= r[0] && mx < r[0] + r[2] && my >= r[1] && my < r[1] + r[3]) hit = e.id();
        }
        return hit;
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        String hover = dragging != null ? dragging : at(mouseX, mouseY);
        for (HudLayout.Element e : HudLayout.ELEMENTS) {
            int[] r = rect(e.id());
            boolean hot = e.id().equals(hover);
            ctx.fill(r[0], r[1], r[0] + r[2], r[1] + r[3], hot ? 0x704FC3F7 : 0x40FFFFFF);
            int c = hot ? 0xFFFFFFFF : 0xFF4FC3F7;
            ctx.fill(r[0], r[1], r[0] + r[2], r[1] + 1, c);
            ctx.fill(r[0], r[1] + r[3] - 1, r[0] + r[2], r[1] + r[3], c);
            ctx.fill(r[0], r[1], r[0] + 1, r[1] + r[3], c);
            ctx.fill(r[0] + r[2] - 1, r[1], r[0] + r[2], r[1] + r[3], c);
            String name = textRenderer.trimToWidth(e.name(), Math.max(10, r[2] - 4));
            ctx.drawCenteredTextWithShadow(textRenderer, name, r[0] + r[2] / 2, r[1] + r[3] / 2 - 4, 0xFFFFFFFF);
        }
        ctx.drawCenteredTextWithShadow(textRenderer, "Drag the boxes to move the HUD. Right-click a box to reset it.",
                width / 2, height - 42, 0xFFFFD54F);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        String id = at(mx, my);
        if (id == null) return false;
        if (button == 1) {
            HudLayout.setOffset(id, 0, 0);
            return true;
        }
        if (button != 0) return false;
        dragging = id;
        grabX = mx;
        grabY = my;
        int[] o = HudLayout.clamped(id, width, height);
        startDx = o[0];
        startDy = o[1];
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging == null) return super.mouseDragged(mx, my, button, dx, dy);
        HudLayout.setOffset(dragging, startDx + (int) Math.round(mx - grabX), startDy + (int) Math.round(my - grabY));
        int[] c = HudLayout.clamped(dragging, width, height); // keep it on screen
        HudLayout.setOffset(dragging, c[0], c[1]);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        dragging = null;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public void removed() {
        HnsConfig.save();
    }

    @Override
    public void close() {
        if (client != null) client.setScreen(parent);
    }
}
