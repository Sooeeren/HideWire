package com.hideandseek.game;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.hideandseek.net.Envelope;
import com.hideandseek.net.Session;
import com.hideandseek.ui.MapView;
import com.hideandseek.ui.RenderUtil;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.List;

/**
 * After a round, the host sends where everyone went (sampled about once a second) and where each hider hid.
 * The area map shows it like a replay, until the next round starts.
 */
public final class RevealMap {
    public record Trail(String name, boolean seeker, float[] xz, double[] spot) { }

    private static final List<Trail> TRAILS = new ArrayList<>();
    private static int round = -1;
    private static final int[] COLORS = {0xFF4FC3F7, 0xFF81C784, 0xFFFFD54F, 0xFFBA68C8, 0xFFFF8A65, 0xFF4DD0E1, 0xFFAED581, 0xFFF06292};

    private RevealMap() { }

    public static void onTrails(Envelope e) {
        TRAILS.clear();
        JsonObject b = e.body();
        round = b.has("round") ? b.get("round").getAsInt() : -1;
        JsonElement list = b.get("players");
        if (!(list instanceof JsonArray arr)) return;
        for (JsonElement el : arr) {
            JsonObject o = el.getAsJsonObject();
            JsonArray pts = o.getAsJsonArray("pts");
            float[] xz = new float[pts.size() * 2];
            for (int i = 0; i < pts.size(); i++) {
                JsonArray p = pts.get(i).getAsJsonArray();
                xz[i * 2] = p.get(0).getAsFloat();
                xz[i * 2 + 1] = p.get(1).getAsFloat();
            }
            double[] spot = null;
            if (o.has("spot")) {
                JsonArray sp = o.getAsJsonArray("spot");
                spot = new double[]{sp.get(0).getAsDouble(), sp.get(1).getAsDouble()};
            }
            TRAILS.add(new Trail(o.get("name").getAsString(), o.has("seeker") && o.get("seeker").getAsBoolean(), xz, spot));
        }
    }

    /** Shown from the end of the round until the next one starts. */
    public static boolean visible(Session s) {
        return !TRAILS.isEmpty() && s.state.round == round && (s.state.phase == Phase.REVEAL || s.state.phase == Phase.LOBBY);
    }

    public static void render(DrawContext ctx, TextRenderer tr, MapView view, Session s) {
        if (!visible(s)) return;
        int i = 0;
        for (Trail t : TRAILS) {
            int color = t.seeker ? 0xFFEF5350 : COLORS[i++ % COLORS.length];
            for (int k = 2; k + 1 < t.xz.length; k += 2) {
                RenderUtil.line(ctx, (float) view.sx(t.xz[k - 2]), (float) view.sy(t.xz[k - 1]),
                        (float) view.sx(t.xz[k]), (float) view.sy(t.xz[k + 1]), 1.5f, (color & 0x00FFFFFF) | 0xB0000000);
            }
            if (t.spot != null) view.renderMarker(ctx, tr, t.spot[0], t.spot[1], "⌂ " + t.name, color);
            else if (t.xz.length >= 2) view.renderMarker(ctx, tr, t.xz[t.xz.length - 2], t.xz[t.xz.length - 1], t.name, color);
        }
    }
}
