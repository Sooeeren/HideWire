package com.hideandseek.ui;

import com.hideandseek.game.ClientEvents;
import com.hideandseek.game.SpinInfo;
import com.hideandseek.net.Session;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.RotationAxis;

/** The spinning wheel. Every client animates the same host-decided spin in sync. */
public class WheelScreen extends com.hideandseek.compat.CompatScreen {
    private static final int[] COLORS = {
            0xFFE53935, 0xFF1E88E5, 0xFF43A047, 0xFFFDD835, 0xFF8E24AA, 0xFFFB8C00,
            0xFF00ACC1, 0xFFD81B60, 0xFF7CB342, 0xFF5E35B1, 0xFF6D4C41, 0xFF3949AB
    };
    private int lastSlice = -1;
    private boolean finished;
    private long spinId;

    public WheelScreen() {
        super(Text.literal("Wheel"));
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private static float ease(float t) {
        float u = 1 - t;
        return 1 - u * u * u * u;
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        Session s = Session.get();
        SpinInfo sp = s == null ? null : s.state.spin;
        if (sp == null || sp.labels == null || sp.labels.isEmpty()) {
            ctx.drawCenteredTextWithShadow(textRenderer, "Waiting for the host...", width / 2, height / 2, 0xFFFFFFFF);
            return;
        }
        if (sp.startAt != spinId) {
            spinId = sp.startAt;
            finished = false;
            lastSlice = -1;
        }
        int n = sp.labels.size();
        long now = s.hostNow();
        float t = Math.max(0, Math.min(1, (now - sp.startAt) / (float) sp.durationMs));
        float rot = sp.totalRotation() * ease(t);
        boolean weighted = sp.weights != null && "seeker".equals(sp.kind);

        String title = "seeker".equals(sp.kind) ? "Who will be the seeker?" : "Which area will we play in?";
        ctx.drawCenteredTextWithShadow(textRenderer, title, width / 2, 8, 0xFFFFFFFF);

        float cx = width / 2f, cy = height / 2f + 6;
        float r = Math.max(40, Math.min(width, height) / 2f - 34);
        // shadow + rim
        RenderUtil.circle(ctx, cx + 3, cy + 4, r + 9, 0x60000000);
        RenderUtil.circle(ctx, cx, cy, r + 8, 0xFF3E2723);
        RenderUtil.circle(ctx, cx, cy, r + 5, 0xFF5D4037);
        for (int i = 0; i < n; i++) {
            float a0 = sp.sliceStart(i) + rot, sweep = sp.sliceSweep(i);
            int col = COLORS[i % COLORS.length];
            RenderUtil.slice(ctx, cx, cy, r, a0, a0 + sweep, col);
            // lighter inner part for a bit of depth
            RenderUtil.slice(ctx, cx, cy, r * 0.55f, a0, a0 + sweep, 0x22FFFFFF);
        }
        for (int i = 0; i < n; i++) {
            double rad = Math.toRadians(sp.sliceStart(i) + rot);
            float ex = cx + (float) (r * Math.sin(rad)), ey = cy - (float) (r * Math.cos(rad));
            RenderUtil.line(ctx, cx, cy, ex, ey, 1.5f, 0xC0000000);
            // pegs on the rim
            RenderUtil.circle(ctx, cx + (float) ((r + 3) * Math.sin(rad)), cy - (float) ((r + 3) * Math.cos(rad)), 2.2f, 0xFFFFE082);
        }
        float total = 0;
        if (weighted) for (float w : sp.weights) total += w;
        for (int i = 0; i < n; i++) {
            float sweep = sp.sliceSweep(i);
            float mid = sp.sliceStart(i) + sweep / 2 + rot;
            String label = sp.labels.get(i);
            if (weighted && total > 0) label += " " + Math.round(100 * sp.weights.get(i) / total) + "%";
            int maxW = (int) Math.min(r * 0.8f, Math.max(14, Math.toRadians(sweep) * r * 0.6f * 2.4f));
            label = textRenderer.trimToWidth(label, maxW);
            int lw = textRenderer.getWidth(label);
            float norm = ((mid % 360f) + 360f) % 360f;
            ctx.getMatrices().push();
            ctx.getMatrices().translate(cx, cy, 0);
            if (norm > 180f) {
                // left half: flip so the name isn't upside down
                ctx.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotationDegrees(mid + 90));
                ctx.drawTextWithShadow(textRenderer, label, -(int) (r * 0.6f) - lw / 2, -4, 0xFFFFFFFF);
            } else {
                ctx.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotationDegrees(mid - 90));
                ctx.drawTextWithShadow(textRenderer, label, (int) (r * 0.6f) - lw / 2, -4, 0xFFFFFFFF);
            }
            ctx.getMatrices().pop();
        }
        // hub
        RenderUtil.circle(ctx, cx, cy, Math.max(7, r * 0.13f), 0xFF3E2723);
        RenderUtil.circle(ctx, cx, cy, Math.max(5, r * 0.10f), 0xFFFFC107);
        RenderUtil.circle(ctx, cx, cy, Math.max(2, r * 0.04f), 0xFFFFF8E1);
        // pointer at 12 o'clock, pointing into the wheel
        float py = cy - r - 10;
        RenderUtil.triangle(ctx, cx - 11, py - 4, cx + 11, py - 4, cx, py + 18, 0xFFFFFFFF);
        RenderUtil.triangle(ctx, cx - 8, py - 2, cx + 8, py - 2, cx, py + 14, 0xFFE53935);

        float pointerAngle = ((-rot) % 360f + 360f) % 360f;
        int current = sp.sliceAt(pointerAngle);
        if (t > 0 && t < 1 && current != lastSlice) {
            lastSlice = current;
            ClientEvents.ui(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 1.6f);
        }
        if (t >= 1) {
            if (!finished) {
                finished = true;
                ClientEvents.ui(SoundEvents.ENTITY_PLAYER_LEVELUP, 1.0f);
            }
            String result = sp.labels.get(sp.winner);
            String text = "seeker".equals(sp.kind) ? result + " is the seeker!" : "Area: " + result;
            float scale = Math.min(2f, (width - 24f) / Math.max(1, textRenderer.getWidth(text)));
            int tw = (int) (textRenderer.getWidth(text) * scale);
            ctx.fill(width / 2 - tw / 2 - 8, height - 30, width / 2 + tw / 2 + 8, height - 6, 0xD0000000);
            ctx.getMatrices().push();
            ctx.getMatrices().translate(width / 2f, height - 18 - 4 * scale, 0);
            ctx.getMatrices().scale(scale, scale, 1);
            ctx.drawCenteredTextWithShadow(textRenderer, text, 0, 0, 0xFFFFD54F);
            ctx.getMatrices().pop();
        } else if (t == 0) {
            ctx.drawCenteredTextWithShadow(textRenderer, "Get ready...", width / 2, height - 20, 0xFFAAAAAA);
        }
    }
}
