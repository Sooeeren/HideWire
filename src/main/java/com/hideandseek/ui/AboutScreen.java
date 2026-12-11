package com.hideandseek.ui;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.RotationAxis;

/** Credits page. */
public class AboutScreen extends com.hideandseek.compat.CompatScreen {
    private static final int[] WHEEL = {0xFFE53935, 0xFF1E88E5, 0xFF43A047, 0xFFFDD835, 0xFF8E24AA, 0xFFFB8C00, 0xFF00ACC1, 0xFFD81B60};
    private static final String[] CHIPS = {
            "Seeker wheel", "Area voting", "Infection mode", "Taunts", "Seeker glow",
            "Map editor", "Map sharing", "Host handover", "No port forwarding", "Fair odds"
    };
    private final Screen parent;
    private final long opened = System.currentTimeMillis();

    public AboutScreen(Screen parent) {
        super(Text.literal("About"));
        this.parent = parent;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    protected void init() {
        addDrawableChild(ButtonWidget.builder(Text.literal("Back"), b -> close())
                .dimensions(width / 2 - 50, height - 26, 100, 20).build());
    }

    private static String version() {
        return FabricLoader.getInstance().getModContainer("hideandseek")
                .map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
    }

    /** Pastel rainbow color for hue h in 0..1 (saturation 0.55, full brightness). */
    private static int hsv(float h) {
        float s = 0.55f, v = 1f;
        float hh = (h - (float) Math.floor(h)) * 6f;
        int i = (int) hh;
        float f = hh - i, p = v * (1 - s), q = v * (1 - s * f), u = v * (1 - s * (1 - f));
        float r, g, b;
        switch (i) {
            case 0 -> { r = v; g = u; b = p; }
            case 1 -> { r = q; g = v; b = p; }
            case 2 -> { r = p; g = v; b = u; }
            case 3 -> { r = p; g = q; b = v; }
            case 4 -> { r = u; g = p; b = v; }
            default -> { r = v; g = p; b = q; }
        }
        return 0xFF000000 | ((int) (r * 255) << 16) | ((int) (g * 255) << 8) | (int) (b * 255);
    }

    @Override
    protected void drawBehind(DrawContext ctx, int mouseX, int mouseY, float delta) {
        float t = (System.currentTimeMillis() - opened) / 1000f;
        ctx.fillGradient(0, 0, width, height, 0xF0101828, 0xF0281030);
        // big slowly turning wheel in the background
        float cx = width / 2f, cy = height / 2f, r = Math.max(width, height) * 0.55f;
        float rot = t * 8f;
        for (int i = 0; i < WHEEL.length; i++) {
            float a0 = i * 45f + rot;
            RenderUtil.slice(ctx, cx, cy, r, a0, a0 + 45f, (WHEEL[i] & 0x00FFFFFF) | 0x1C000000);
        }
        // drifting sparkles
        for (int i = 0; i < 40; i++) {
            float sx = (float) ((i * 97.3 + t * (6 + i % 5) * 3) % (width + 20)) - 10;
            float sy = (float) ((i * 53.7 + Math.sin(t * 0.7 + i) * 12) % height);
            int a = (int) (90 + 80 * Math.sin(t * 2 + i));
            ctx.fill((int) sx, (int) sy, (int) sx + 1, (int) sy + 1, (a << 24) | 0xFFFFFF);
        }
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        float t = (System.currentTimeMillis() - opened) / 1000f;
        int cardW = Math.min(width - 20, 320), cardH = Math.min(height - 40, 190);
        int x0 = width / 2 - cardW / 2, y0 = Math.max(6, (height - 30) / 2 - cardH / 2);
        // card with a glowing border
        int glow = hsv((t * 0.08f) % 1f);
        ctx.fill(x0 - 2, y0 - 2, x0 + cardW + 2, y0 + cardH + 2, (glow & 0x00FFFFFF) | 0x80000000);
        ctx.fill(x0, y0, x0 + cardW, y0 + cardH, 0xE0101018);
        ctx.fillGradient(x0, y0, x0 + cardW, y0 + 40, 0x40FFFFFF, 0x00FFFFFF);

        // little spinning wheel next to the title
        float wr = 12, wx = x0 + 24, wy = y0 + 22;
        for (int i = 0; i < WHEEL.length; i++) {
            float a0 = i * 45f + t * 120f;
            RenderUtil.slice(ctx, wx, wy, wr, a0, a0 + 45f, WHEEL[i]);
        }
        RenderUtil.circle(ctx, wx, wy, 3, 0xFFFFC107);
        RenderUtil.triangle(ctx, wx - 4, wy - wr - 5, wx + 4, wy - wr - 5, wx, wy - wr + 2, 0xFFFFFFFF);

        // title: each letter in its own color, gently bobbing
        String title = "HIDE & SEEK";
        float scale = 2.5f;
        int tw = (int) (textRenderer.getWidth(title) * scale);
        float tx = width / 2f - tw / 2f + 10;
        float cursor = 0;
        for (int i = 0; i < title.length(); i++) {
            String ch = String.valueOf(title.charAt(i));
            float bob = (float) Math.sin(t * 3 + i * 0.6) * 1.5f;
            ctx.getMatrices().push();
            ctx.getMatrices().translate(tx + cursor * scale, y0 + 12 + bob, 0);
            ctx.getMatrices().scale(scale, scale, 1);
            ctx.drawTextWithShadow(textRenderer, ch, 0, 0, hsv((i * 0.07f + t * 0.1f) % 1f));
            ctx.getMatrices().pop();
            cursor += textRenderer.getWidth(ch);
        }

        int y = y0 + 44;
        ctx.drawCenteredTextWithShadow(textRenderer, "Client-side hide & seek for any server", width / 2, y, 0xFFBBBBBB);
        y += 18;

        // the credit line, with a beating heart
        String credit = "vibe coded by Soeren \u00D7 Claude";
        ctx.getMatrices().push();
        ctx.getMatrices().translate(width / 2f, y, 0);
        ctx.getMatrices().scale(1.5f, 1.5f, 1);
        ctx.drawCenteredTextWithShadow(textRenderer, credit, 0, 0, 0xFFFFD54F);
        ctx.getMatrices().pop();
        float beat = 1f + 0.18f * (float) Math.max(0, Math.sin(t * 6));
        int hx = width / 2 + (int) (textRenderer.getWidth(credit) * 0.75f) + 10;
        ctx.getMatrices().push();
        ctx.getMatrices().translate(hx, y + 5, 0);
        ctx.getMatrices().scale(1.5f * beat, 1.5f * beat, 1);
        ctx.drawCenteredTextWithShadow(textRenderer, "\u2764", 0, -4, 0xFFFF5252);
        ctx.getMatrices().pop();
        y += 22;

        // feature chips, wrapped to the card width
        int cx = x0 + 10, rowY = y;
        for (int i = 0; i < CHIPS.length; i++) {
            int w = textRenderer.getWidth(CHIPS[i]) + 10;
            if (cx + w > x0 + cardW - 10) {
                cx = x0 + 10;
                rowY += 15;
            }
            if (rowY > y0 + cardH - 36) break;
            int col = WHEEL[i % WHEEL.length];
            boolean hover = mouseX >= cx && mouseX < cx + w && mouseY >= rowY && mouseY < rowY + 12;
            ctx.fill(cx, rowY, cx + w, rowY + 12, (col & 0x00FFFFFF) | (hover ? 0xC0000000 : 0x60000000));
            ctx.fill(cx, rowY + 11, cx + w, rowY + 12, col);
            ctx.drawTextWithShadow(textRenderer, CHIPS[i], cx + 5, rowY + 2, 0xFFFFFFFF);
            cx += w + 4;
        }

        int tagEnd = rowY + 20;
        if (tagEnd < y0 + cardH - 30) {
            ctx.drawCenteredTextWithShadow(textRenderer, "Have fun hiding \u2014 and don't fly!", width / 2, tagEnd, 0xFF9E9E9E);
        }
        String foot = "v" + version() + "  \u2022  Minecraft " + SharedConstants.getGameVersion().getName() + "  \u2022  made with Claude";
        ctx.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(foot, cardW - 10), width / 2, y0 + cardH - 14, 0xFF888888);
    }

    @Override
    public void close() {
        if (client != null) client.setScreen(parent);
    }
}
