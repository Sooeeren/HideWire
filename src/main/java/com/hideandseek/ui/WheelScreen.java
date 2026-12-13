package com.hideandseek.ui;

import com.hideandseek.game.ClientEvents;
import com.hideandseek.game.Settings;
import com.hideandseek.game.SpinInfo;
import com.hideandseek.game.WheelArt;
import com.hideandseek.net.Session;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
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
    /** Host settings preview: a slowly turning example wheel instead of the room's spin. */
    private final SpinInfo preview;
    private final Screen parent;

    public WheelScreen() {
        this(null, null);
    }

    public WheelScreen(SpinInfo preview, Screen parent) {
        super(Text.literal("Wheel"));
        this.preview = preview;
        this.parent = parent;
    }

    @Override
    public void close() {
        if (client != null) client.setScreen(parent);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private static float ease(float t) {
        float u = 1 - t;
        return 1 - u * u * u * u;
    }

    /** One picture over the whole wheel, cropped to a square, turning with the wheel. */
    private static void drawPictureWhole(DrawContext ctx, Identifier tex, float cx, float cy, float r, float rot) {
        float aspect = WheelArt.aspect();
        float su = aspect > 1 ? 1 / aspect : 1, sv = aspect < 1 ? aspect : 1;
        int segs = 90;
        float[] v = new float[segs * 12];
        int k = 0;
        for (int i = 0; i < segs; i++) {
            for (int[] corner : new int[][]{{0, 0}, {i, 1}, {i + 1, 1}}) {
                double local = Math.toRadians(360.0 * corner[0] / segs);
                double screen = local + Math.toRadians(rot);
                float rho = corner[1];
                v[k++] = cx + (float) (r * rho * Math.sin(screen));
                v[k++] = cy - (float) (r * rho * Math.cos(screen));
                v[k++] = 0.5f + 0.5f * rho * (float) Math.sin(local) * su;
                v[k++] = 0.5f - 0.5f * rho * (float) Math.cos(local) * sv;
            }
        }
        RenderUtil.texturedTriangles(ctx, tex, v, k, 0xFFFFFFFF);
    }

    /** The picture again in every slice, its top along the rim. */
    private static void drawPictureInSlice(DrawContext ctx, Identifier tex, float cx, float cy, float r, float a0, float sweep) {
        int segs = Math.max(2, (int) Math.ceil(sweep / 4f)), rings = 6;
        float[] v = new float[segs * rings * 24];
        int k = 0;
        for (int i = 0; i < segs; i++) {
            for (int j = 0; j < rings; j++) {
                int[][] quad = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j}, {i + 1, j + 1}, {i, j + 1}};
                for (int[] c : quad) {
                    float u = (float) c[0] / segs, rho = (float) c[1] / rings;
                    double ang = Math.toRadians(a0 + sweep * u);
                    v[k++] = cx + (float) (r * rho * Math.sin(ang));
                    v[k++] = cy - (float) (r * rho * Math.cos(ang));
                    v[k++] = u;
                    v[k++] = 1 - rho;
                }
            }
        }
        RenderUtil.texturedTriangles(ctx, tex, v, k, 0xFFFFFFFF);
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        Session s = Session.get();
        SpinInfo sp = preview != null ? preview : s == null ? null : s.state.spin;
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
        long now = s == null ? 0 : s.hostNow();
        float t = preview != null ? 0 : Math.max(0, Math.min(1, (now - sp.startAt) / (float) sp.durationMs));
        float rot = preview != null ? (System.currentTimeMillis() % 36000) / 100f : sp.totalRotation() * ease(t);
        boolean weighted = sp.weights != null && !"zone".equals(sp.kind);
        Settings settings = s == null ? null : s.state.settings;
        Identifier picture = settings == null ? null : WheelArt.texture(settings);

        String title = preview != null ? "Wheel preview (Esc to go back)"
                : "sardine".equals(sp.kind) ? "Who hides (everyone else seeks)?"
                : "seeker".equals(sp.kind) ? (s != null && s.state.seekerIds.size() > 0 ? "Who will be the next seeker?" : "Who will be the seeker?")
                : "Which area will we play in?";
        ctx.drawCenteredTextWithShadow(textRenderer, title, width / 2, 8, 0xFFFFFFFF);

        float cx = width / 2f, cy = height / 2f + 6;
        float r = Math.max(40, Math.min(width, height) / 2f - 34);
        // shadow + rim
        RenderUtil.circle(ctx, cx + 3, cy + 4, r + 9, 0x60000000);
        RenderUtil.circle(ctx, cx, cy, r + 8, 0xFF3E2723);
        RenderUtil.circle(ctx, cx, cy, r + 5, 0xFF5D4037);
        if (picture != null) {
            if (settings.wheelStyle == Settings.WheelStyle.REPEAT) {
                for (int i = 0; i < n; i++) drawPictureInSlice(ctx, picture, cx, cy, r, sp.sliceStart(i) + rot, sp.sliceSweep(i));
            } else {
                drawPictureWhole(ctx, picture, cx, cy, r, rot);
            }
        }
        for (int i = 0; i < n; i++) {
            float a0 = sp.sliceStart(i) + rot, sweep = sp.sliceSweep(i);
            int col = COLORS[i % COLORS.length];
            if (picture != null) {
                // a see-through tint keeps the slices apart without hiding the picture
                RenderUtil.slice(ctx, cx, cy, r, a0, a0 + sweep, (col & 0xFFFFFF) | 0x58000000);
                continue;
            }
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

        if (preview != null) return; // no ticking or result in the preview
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
            String text = "sardine".equals(sp.kind) ? result + " hides!" : "seeker".equals(sp.kind) ? result + " is a seeker!" : "Area: " + result;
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
