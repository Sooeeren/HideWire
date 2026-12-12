package com.hideandseek.ui;

import com.hideandseek.HnsConfig;
import net.minecraft.client.gui.DrawContext;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lets players move HUD pieces around. Each piece is drawn between {@link #begin} and {@link #end}, which shift it
 * by the player's saved offset and remember where it was drawn, so the layout editor can show a box for it.
 */
public final class HudLayout {
    public record Element(String id, String name) { }

    public static final List<Element> ELEMENTS = List.of(
            new Element("top", "Timer & role"),
            new Element("phases", "Phase list"),
            new Element("compass", "Area arrow"),
            new Element("banner", "Reminders"),
            new Element("players", "Players & distances"),
            new Element("badge", "Area badge"),
            new Element("toasts", "Messages"),
            new Element("taunt", "Taunt key"));

    private static final int[] ZERO = {0, 0};
    /** Last drawn rectangle of each piece, without its offset: x, y, w, h. */
    private static final Map<String, int[]> BASE = new HashMap<>();
    private static String cur;
    private static int[] curRect;

    private HudLayout() { }

    public static int[] offset(String id) {
        int[] o = HnsConfig.get().hudOffsets.get(id);
        return o == null || o.length < 2 ? ZERO : o;
    }

    public static void setOffset(String id, int dx, int dy) {
        if (dx == 0 && dy == 0) HnsConfig.get().hudOffsets.remove(id);
        else HnsConfig.get().hudOffsets.put(id, new int[]{dx, dy});
    }

    public static void begin(DrawContext ctx, String id) {
        cur = id;
        curRect = null;
        int[] o = clamped(id, ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight());
        ctx.getMatrices().push();
        ctx.getMatrices().translate(o[0], o[1], 0);
    }

    public static void end(DrawContext ctx) {
        if (cur != null && curRect != null) BASE.put(cur, curRect);
        cur = null;
        curRect = null;
        ctx.getMatrices().pop();
    }

    /** Called for everything drawn inside a piece (panels, text lines) to learn its size. */
    public static void mark(int x, int y, int w, int h) {
        if (cur == null) return;
        if (curRect == null) {
            curRect = new int[]{x, y, w, h};
            return;
        }
        int x2 = Math.max(curRect[0] + curRect[2], x + w), y2 = Math.max(curRect[1] + curRect[3], y + h);
        curRect[0] = Math.min(curRect[0], x);
        curRect[1] = Math.min(curRect[1], y);
        curRect[2] = x2 - curRect[0];
        curRect[3] = y2 - curRect[1];
    }

    /** Offset limited so the piece stays on screen (e.g. after the window got smaller). */
    public static int[] clamped(String id, int W, int H) {
        int[] o = offset(id), r = baseRect(id, W, H);
        int dx = Math.max(-r[0], Math.min(W - r[0] - r[2], o[0]));
        int dy = Math.max(-r[1], Math.min(H - r[1] - r[3], o[1]));
        return new int[]{dx, dy};
    }

    /** Where the piece sits without an offset: last drawn, or a typical size if it hasn't been shown yet. */
    public static int[] baseRect(String id, int W, int H) {
        int[] r = BASE.get(id);
        if (r != null) return r;
        return switch (id) {
            case "top" -> new int[]{W / 2 - 90, 3, 180, 41};
            case "phases" -> new int[]{3, H / 2 - 60, 110, 100};
            case "compass" -> new int[]{W / 2 - 60, 48, 120, 46};
            case "banner" -> new int[]{W / 2 - 120, 100, 240, 14};
            case "players" -> new int[]{W - 134, H / 2 - 45, 130, 70};
            case "badge" -> new int[]{W - 144, H - 60, 140, 44};
            case "toasts" -> new int[]{W - 200, 52, 196, 40};
            default -> new int[]{W - 70, H - 72, 64, 10};
        };
    }
}
