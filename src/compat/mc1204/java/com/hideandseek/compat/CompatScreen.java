package com.hideandseek.compat;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Screen base that hides the 1.20.1 vs 1.20.2+ differences in background drawing and scrolling. */
public abstract class CompatScreen extends Screen {
    protected CompatScreen(Text title) {
        super(title);
    }

    /** Drawn after the vanilla background but before widgets. */
    protected void drawBehind(DrawContext ctx, int mouseX, int mouseY, float delta) { }

    /** Mouse wheel; return true if handled. */
    protected boolean onScroll(double mouseX, double mouseY, double amount) {
        return false;
    }

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.renderBackground(ctx, mouseX, mouseY, delta);
        drawBehind(ctx, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        return onScroll(mouseX, mouseY, vertical) || super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }
}
