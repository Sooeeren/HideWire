package com.hideandseek.ui;

import com.hideandseek.HideAndSeekClient;
import com.hideandseek.game.*;
import com.hideandseek.map.MapPack;
import com.hideandseek.map.MapShare;
import com.hideandseek.map.PackManager;
import com.hideandseek.map.TileRecorder;
import com.hideandseek.map.Zone;
import com.hideandseek.net.Session;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.MathHelper;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Everything drawn over the game: timer, phase list, area compass, warnings, toasts, blackouts. */
public final class Hud {
    private record Toast(String text, int color, long until) { }

    private static final int PANEL = 0x90000000;
    private static final List<Toast> TOASTS = new ArrayList<>();
    private static String revealName;
    private static double revealX, revealZ;
    private static long revealUntil;
    /** Seek stage 4: the host's rounded distance from us to each other player. */
    private static java.util.Map<java.util.UUID, Integer> distances = java.util.Map.of();
    private static long distancesAt;

    public static void setDistances(com.google.gson.JsonObject d) {
        java.util.Map<java.util.UUID, Integer> m = new java.util.HashMap<>();
        for (var en : d.entrySet()) {
            try {
                m.put(java.util.UUID.fromString(en.getKey()), en.getValue().getAsInt());
            } catch (Exception ignored) {
            }
        }
        distances = m;
        distancesAt = System.currentTimeMillis();
    }

    private Hud() { }

    public static void toast(String text, int color) {
        if (text == null) return;
        text = Tr.show(text); // host messages arrive as translation keys
        TOASTS.add(new Toast(text, color, System.currentTimeMillis() + 6000));
        while (TOASTS.size() > 5) TOASTS.remove(0);
    }

    public static void setReveal(String name, double x, double y, double z) {
        revealName = name;
        revealX = x;
        revealZ = z;
        revealUntil = System.currentTimeMillis() + 20000;
    }

    public static void clearReveal() {
        revealUntil = 0;
    }

    public static void render(DrawContext ctx) {
        MinecraftClient mc = MinecraftClient.getInstance();
        TextRenderer tr = mc.textRenderer;
        int W = ctx.getScaledWindowWidth(), H = ctx.getScaledWindowHeight();
        Session s = Session.get();
        if (s != null && ClientGame.flyBlocked) {
            renderBlackout(ctx, tr, W, H, "No flying!", 0xFFEF5350, "Land to keep playing.", null);
        } else if (s != null && ClientGame.camBlocked) {
            renderBlackout(ctx, tr, W, H, "No freecam!", 0xFFEF5350, "Turn freecam off to keep seeking.", null);
        } else if (s != null && ClientGame.seekerBlind) {
            renderBlackout(ctx, tr, W, H, s.state.infection() ? "You are PATIENT ZERO" : "You are the SEEKER", 0xFFEF5350,
                    "The others are hiding. No peeking!", RenderUtil.time(s.state.phaseEnd - s.hostNow()));
        }
        if (mc.options.hudHidden) return;

        if (TileRecorder.isActive()) {
            MapPack p = PackManager.getActive();
            boolean ok = p != null && TileRecorder.dimensionMatches(mc, p);
            ctx.drawTextWithShadow(tr, ok ? "● REC  " + p.name : "● REC paused (wrong dimension)", 4, 4,
                    ok ? 0xFFFF5555 : 0xFFAAAAAA);
        }

        if (s != null) {
            GameState st = s.state;
            ClientPlayerEntity p = mc.player;
            HudLayout.begin(ctx, "top");
            int topBottom = renderTop(ctx, tr, s, W);
            HudLayout.end(ctx);
            HudLayout.begin(ctx, "phases");
            renderPhaseList(ctx, tr, s, H);
            HudLayout.end(ctx);
            if (p != null) {
                HudLayout.begin(ctx, "compass");
                int y = renderCompass(ctx, tr, s, p, W, topBottom + 4);
                y = renderReveal(ctx, tr, p, W, y);
                HudLayout.end(ctx);
                HudLayout.begin(ctx, "banner");
                renderBanner(ctx, tr, s, mc, W, y);
                HudLayout.end(ctx);
                HudLayout.begin(ctx, "players");
                renderPlayers(ctx, tr, s, p, W, H);
                HudLayout.end(ctx);
                HudLayout.begin(ctx, "badge");
                renderZoneBadge(ctx, tr, s, W, H);
                HudLayout.end(ctx);
                renderOutWarning(ctx, tr, s, W, H);
                HudLayout.begin(ctx, "taunt");
                renderTaunt(ctx, tr, s, W, H);
                HudLayout.end(ctx);
            }
            int by = H - 12;
            if (!s.connected || s.status.startsWith("Host")) {
                ctx.drawTextWithShadow(tr, "Hide & Seek: " + s.status, 4, by, 0xFFFFAA00);
                by -= 11;
            }
            String dl = MapShare.progress();
            if (dl != null) ctx.drawTextWithShadow(tr, dl + " (from the host)", 4, by, 0xFF81C784);
        }
        int toastY = s == null ? 4 : s.state.phase == Phase.LOBBY ? 16 : 52;
        HudLayout.begin(ctx, "toasts");
        renderToasts(ctx, tr, W, toastY);
        HudLayout.end(ctx);
    }

    // ------------------------------------------------------------------ pieces

    private static void panel(DrawContext ctx, int x, int y, int w, int h) {
        HudLayout.mark(x, y, w, h);
        ctx.fill(x, y, x + w, y + h, PANEL);
    }

    /**
     * Above everything else on the HUD: chat and other HUD layers sit at a higher depth than the HUD callback,
     * so without lifting the blackout they would punch see-through holes into it.
     * (1.20.5+ stacks HUD layers much higher and has a deeper GUI depth range.)
     */
    private static final float TOP_Z = net.minecraft.SharedConstants.getProtocolVersion() >= 766 ? 6000f : 900f;

    private static void renderBlackout(DrawContext ctx, TextRenderer tr, int W, int H, String title, int color, String sub, String big) {
        ctx.getMatrices().push();
        ctx.getMatrices().translate(0, 0, TOP_Z);
        ctx.fill(0, 0, W, H, 0xFF000000);
        renderBlackoutText(ctx, tr, W, H, title, color, sub, big);
        ctx.getMatrices().pop();
    }

    private static void renderBlackoutText(DrawContext ctx, TextRenderer tr, int W, int H, String title, int color, String sub, String big) {
        ctx.getMatrices().push();
        ctx.getMatrices().translate(W / 2f, H / 2f - 30, 0);
        ctx.getMatrices().scale(2f, 2f, 1);
        ctx.drawCenteredTextWithShadow(tr, title, 0, 0, color);
        if (big != null) {
            ctx.getMatrices().scale(2f, 2f, 1);
            ctx.drawCenteredTextWithShadow(tr, big, 0, 8, 0xFFFFFFFF);
        }
        ctx.getMatrices().pop();
        ctx.drawCenteredTextWithShadow(tr, sub, W / 2, H / 2 + 40, 0xFFAAAAAA);
    }

    /** Top-center box: phase + timer, area, role. Returns its bottom y. */
    private static int renderTop(DrawContext ctx, TextRenderer tr, Session s, int W) {
        GameState st = s.state;
        int cx = W / 2;
        if (st.phase == Phase.LOBBY) {
            String mode = switch (st.settings.mode) {
                case INFECTION -> "Infection";
                case SARDINES -> "Sardines";
                case TEAMS -> "Teams";
                case HOT_POTATO -> "Hot potato";
                default -> "Normal";
            };
            String t = "Hide & Seek • " + mode + " • Room " + s.code
                    + " • " + st.players.size() + " players • press "
                    + HideAndSeekClient.KEY_MENU.getBoundKeyLocalizedText().getString();
            t = tr.trimToWidth(t, W - 8);
            ctx.drawCenteredTextWithShadow(tr, t, cx, 4, 0xFFBBBBBB);
            return 14;
        }
        String line1 = st.phase.label + (st.phaseEnd > 0 ? "  " + RenderUtil.time(st.phaseEnd - s.hostNow()) : "");
        Zone z = st.zone();
        String line2 = z != null ? "Area: " + z.label() : null;
        PlayerEntry me = st.player(s.selfId);
        String role = me == null ? "Not playing" : switch (me.role) {
            case SEEKER -> me.found ? "You: SEEKER (infected)" : st.settings.mode == Settings.Mode.HOT_POTATO ? "You: IT! (tag someone)" : "You: SEEKER";
            case HIDER -> me.found ? "You: found (out)" : st.settings.mode == Settings.Mode.TEAMS && me.team > 0
                    ? (me.team == 1 ? "You: \u00A7cRED\u00A7r team" : "You: \u00A79BLUE\u00A7r team") : "You: HIDER";
            default -> "You: spectator";
        };
        String watching = Spectate.watching(MinecraftClient.getInstance());
        if (watching != null) role += "  \u2022  watching " + watching + " (\u2190 \u2192, \u2193 back)";
        else if (Spectate.active()) role += "  \u2022  \u2190 \u2192 to watch others";
        if (st.seeker != null && st.phase != Phase.PICK_AREA) {
            role += "  •  Hiders " + st.hidersLeft() + "/" + st.hidersTotal();
            if (st.infection()) role += "  •  Seekers " + st.seekerCount();
        }
        int maxW = Math.min(W - 16, 300);
        int w = Math.max(tr.getWidth(line1), tr.getWidth(role));
        if (line2 != null) w = Math.max(w, tr.getWidth(line2));
        w = Math.min(maxW, w + 16);
        int x = cx - w / 2, y = 3, h = line2 != null ? 41 : 30;
        panel(ctx, x, y, w, h);
        ctx.drawCenteredTextWithShadow(tr, tr.trimToWidth(line1, w - 8), cx, y + 4, st.phase.color);
        if (st.phaseEnd > st.phaseStart) {
            double frac = (double) (st.phaseEnd - s.hostNow()) / (st.phaseEnd - st.phaseStart);
            frac = Math.max(0, Math.min(1, frac));
            ctx.fill(x + 4, y + 14, x + w - 4, y + 16, 0x40FFFFFF);
            ctx.fill(x + 4, y + 14, x + 4 + (int) ((w - 8) * frac), y + 16, st.phase.color);
        }
        int ty = y + 19;
        if (line2 != null) {
            ctx.drawCenteredTextWithShadow(tr, tr.trimToWidth(line2, w - 8), cx, ty, 0xFF4FC3F7);
            ty += 11;
        }
        ctx.drawCenteredTextWithShadow(tr, tr.trimToWidth(role, w - 8), cx, ty, 0xFFDDDDDD);
        if (st.phase == Phase.REVEAL && st.result != null) {
            String r = tr.trimToWidth(Tr.show(st.result), W - 16);
            int rw = tr.getWidth(r) + 12;
            panel(ctx, cx - rw / 2, y + h + 2, rw, 13);
            ctx.drawCenteredTextWithShadow(tr, r, cx, y + h + 5, 0xFFE1BEE7);
            int hy = y + h + 15;
            if (!st.highlights.isEmpty()) {
                int hw = 0;
                for (String l : st.highlights) hw = Math.max(hw, tr.getWidth(Tr.show(l)));
                hw = Math.min(W - 16, hw + 12);
                panel(ctx, cx - hw / 2, hy + 2, hw, st.highlights.size() * 11 + 4);
                for (int i = 0; i < st.highlights.size(); i++) {
                    ctx.drawCenteredTextWithShadow(tr, tr.trimToWidth(Tr.show(st.highlights.get(i)), hw - 8), cx, hy + 5 + i * 11, 0xFFFFE082);
                }
                hy += st.highlights.size() * 11 + 6;
            }
            if (RevealMap.visible(s)) {
                String m = "Press " + HideAndSeekClient.KEY_MAP.getBoundKeyLocalizedText().getString() + " to see where everyone went";
                ctx.drawCenteredTextWithShadow(tr, m, cx, hy + 3, 0xFFAAAAAA);
                hy += 12;
            }
            return hy;
        }
        return y + h;
    }

    /** Left side: every phase of the round, the current one highlighted with its timer. */
    private static void renderPhaseList(DrawContext ctx, TextRenderer tr, Session s, int H) {
        GameState st = s.state;
        if (st.phase == Phase.LOBBY) return;
        Settings c = st.settings;
        List<Phase> phases = new ArrayList<>(List.of(Phase.SPIN, Phase.PICK_AREA));
        if (c.gather) phases.add(Phase.GATHER);
        phases.addAll(List.of(Phase.HIDE, Phase.SEEK, Phase.REVEAL));
        int current = phases.indexOf(st.phase);
        List<String> left = new ArrayList<>(), right = new ArrayList<>();
        for (Phase ph : phases) {
            left.add(switch (ph) {
                case SPIN -> "Seeker wheel";
                case PICK_AREA -> switch (c.pickMode) {
                    case VOTE -> "Area vote";
                    case HOST -> "Host picks area";
                    case RANDOM -> "Area wheel";
                };
                case GATHER -> "Travel";
                case HIDE -> "Hide";
                case SEEK -> "Seek";
                default -> "Results";
            });
            String dur = switch (ph) {
                case PICK_AREA -> c.pickMode == Settings.PickMode.VOTE ? RenderUtil.time(c.voteSeconds * 1000L) : "";
                case GATHER -> c.travelSeconds > 0 ? RenderUtil.time(c.travelSeconds * 1000L) : "host";
                case HIDE -> RenderUtil.time(c.hideSeconds * 1000L);
                case SEEK -> RenderUtil.time(c.seekSeconds * 1000L);
                default -> "";
            };
            if (ph == st.phase && st.phaseEnd > 0) dur = RenderUtil.time(st.phaseEnd - s.hostNow());
            right.add(dur);
        }
        // extra timers under the phases
        List<String> extraL = new ArrayList<>(), extraR = new ArrayList<>();
        List<Integer> extraC = new ArrayList<>();
        if (st.phase == Phase.SEEK && st.stageMs > 0) {
            long now = s.hostNow();
            for (int k = 1; k <= st.events.size(); k++) {
                long at = st.phaseStart + k * st.stageMs;
                boolean done = st.seekStage >= k, next = st.seekStage == k - 1;
                extraL.add((done ? "\u2714 " : next ? "\u25B6 " : "  ") + SeekStages.name(SeekStages.eventAt(st, k)));
                extraR.add(done ? "" : next ? RenderUtil.time(Math.max(0, at - now)) : RenderUtil.time(k * st.stageMs));
                extraC.add(done ? 0xFF666666 : next ? 0xFFFFD54F : 0xFFAAAAAA);
            }
        }
        if (st.phase == Phase.SEEK && st.nextForcedTaunt > 0) {
            extraL.add("\u266A Forced taunt");
            extraR.add(RenderUtil.time(Math.max(0, st.nextForcedTaunt - s.hostNow())));
            extraC.add(0xFFCE93D8);
        }
        if (TagBall.canThrow(s)) {
            long cd = TagBall.cooldownLeft();
            int balls = TagBall.ballsLeft(s);
            PlayerEntry meE = st.player(s.selfId);
            String count = balls < 0 ? "" : " " + balls + "/" + c.ballAmmo;
            extraL.add("\u2744 Tag ball [" + HideAndSeekClient.KEY_THROW.getBoundKeyLocalizedText().getString() + "]" + count);
            String r = cd > 0 ? String.format("%.1fs", cd / 1000.0) : balls == 0 && meE != null && meE.ballNext > 0
                    ? "+1 in " + RenderUtil.time(Math.max(0, meE.ballNext - s.hostNow())) : "ready";
            extraR.add(r);
            extraC.add(cd > 0 || balls == 0 ? 0xFF888888 : 0xFF81D4FA);
        }
        PlayerEntry meP = st.player(s.selfId);
        if (meP != null && st.phase != Phase.LOBBY && (meP.points > 0 || meP.score > 0)) {
            extraL.add("\u2605 Points");
            extraR.add(meP.points + " (" + meP.score + " total)");
            extraC.add(0xFFFFE082);
        }
        int w = 0;
        for (int i = 0; i < left.size(); i++) w = Math.max(w, tr.getWidth("▶ " + left.get(i)) + tr.getWidth(right.get(i)) + 12);
        for (int i = 0; i < extraL.size(); i++) w = Math.max(w, tr.getWidth(extraL.get(i)) + tr.getWidth(extraR.get(i)) + 12);
        int lineH = 11, h = (phases.size() + extraL.size()) * lineH + 6 + (extraL.isEmpty() ? 0 : 4);
        int x = 3, y = Math.max(50, H / 2 - h / 2 - 20);
        panel(ctx, x, y, w + 6, h);
        for (int i = 0; i < phases.size(); i++) {
            int ly = y + 4 + i * lineH;
            boolean cur = i == current, done = i < current;
            int color = cur ? phases.get(i).color : done ? 0xFF666666 : 0xFFAAAAAA;
            String mark = cur ? "▶ " : done ? "✔ " : "  ";
            if (cur) ctx.fill(x + 1, ly - 2, x + w + 5, ly + 9, 0x30FFFFFF);
            ctx.drawTextWithShadow(tr, mark + left.get(i), x + 4, ly, color);
            String r = right.get(i);
            ctx.drawTextWithShadow(tr, r, x + w + 2 - tr.getWidth(r), ly, color);
        }
        if (extraL.isEmpty()) return;
        int ey = y + 4 + phases.size() * lineH + 2;
        ctx.fill(x + 3, ey - 2, x + w + 3, ey - 1, 0x40FFFFFF);
        for (int i = 0; i < extraL.size(); i++) {
            int ly = ey + 2 + i * lineH;
            ctx.drawTextWithShadow(tr, extraL.get(i), x + 4, ly, extraC.get(i));
            String r = extraR.get(i);
            ctx.drawTextWithShadow(tr, r, x + w + 2 - tr.getWidth(r), ly, extraC.get(i));
        }
    }

    /**
     * Whenever you're outside the area (travelling there, or out of bounds), a big arrow under the top box
     * points the way, with the area name and distance. Returns the next free y.
     */
    private static int renderCompass(DrawContext ctx, TextRenderer tr, Session s, ClientPlayerEntity p, int W, int y) {
        GameState st = s.state;
        Zone z = st.zone();
        boolean roundOn = st.phase == Phase.GATHER || st.phase == Phase.HIDE || st.phase == Phase.SEEK;
        if (z == null || !roundOn || ClientGame.seekerBlind) return y;
        if (ClientGame.inside) {
            if (st.phase == Phase.GATHER) {
                String t = "✔ You're in " + z.name + ". Hiding starts soon...";
                int w = tr.getWidth(t) + 12;
                panel(ctx, W / 2 - w / 2, y, w, 13);
                ctx.drawCenteredTextWithShadow(tr, t, W / 2, y + 3, 0xFF81C784);
                return y + 15;
            }
            return y;
        }
        double tx, tz;
        if (ClientGame.enforce && ClientGame.nearestEdge != null) {
            tx = ClientGame.nearestEdge[0];
            tz = ClientGame.nearestEdge[1];
        } else {
            double[] c = z.center();
            tx = c[0];
            tz = c[1];
        }
        double dist = Math.hypot(tx - p.getX(), tz - p.getZ());
        double targetYaw = Math.toDegrees(Math.atan2(-(tx - p.getX()), tz - p.getZ()));
        float rel = MathHelper.wrapDegrees((float) (targetYaw - p.getYaw()));
        String label = (ClientGame.enforce ? "Back to " : "Go to ") + z.name + "  " + (int) dist + "m";
        int w = Math.max(60, tr.getWidth(label) + 12), h = 46;
        int x = W / 2 - w / 2;
        panel(ctx, x, y, w, h);
        float cx = W / 2f, cy = y + 17;
        double r = Math.toRadians(rel);
        float fx = (float) Math.sin(r), fy = (float) -Math.cos(r), px = -fy, py = fx;
        int col = ClientGame.enforce ? 0xFFFF5252 : 0xFF81C784;
        RenderUtil.triangle(ctx, cx + fx * 12, cy + fy * 12, cx - fx * 8 + px * 9, cy - fy * 8 + py * 9,
                cx - fx * 3, cy - fy * 3, col);
        RenderUtil.triangle(ctx, cx + fx * 12, cy + fy * 12, cx - fx * 3, cy - fy * 3,
                cx - fx * 8 - px * 9, cy - fy * 8 - py * 9, col);
        ctx.drawCenteredTextWithShadow(tr, label, W / 2, y + 34, 0xFFFFFFFF);
        renderCrosshairArrow(ctx, tr, rel, (int) dist, col);
        return y + h + 2;
    }

    /** A second, smaller arrow circling the crosshair, so you can follow it without looking up. */
    private static void renderCrosshairArrow(DrawContext ctx, TextRenderer tr, float relYaw, int dist, int col) {
        int W = ctx.getScaledWindowWidth(), H = ctx.getScaledWindowHeight();
        int[] off = HudLayout.clamped("compass", W, H);
        ctx.getMatrices().push();
        ctx.getMatrices().translate(-off[0], -off[1], 0);
        double r = Math.toRadians(relYaw);
        float fx = (float) Math.sin(r), fy = (float) -Math.cos(r), px = -fy, py = fx;
        float ring = 26, cx = W / 2f + fx * ring, cy = H / 2f + fy * ring;
        int pulse = (int) (180 + 75 * Math.sin(System.currentTimeMillis() / 200.0));
        int c = (pulse << 24) | (col & 0xFFFFFF);
        RenderUtil.triangle(ctx, cx + fx * 8, cy + fy * 8, cx - fx * 5 + px * 6, cy - fy * 5 + py * 6, cx - fx * 2, cy - fy * 2, c);
        RenderUtil.triangle(ctx, cx + fx * 8, cy + fy * 8, cx - fx * 2, cy - fy * 2, cx - fx * 5 - px * 6, cy - fy * 5 - py * 6, c);
        String d = dist + "m";
        float tx = W / 2f + fx * (ring + 16), ty = H / 2f + fy * (ring + 16) - 4;
        ctx.drawTextWithShadow(tr, d, (int) (tx - tr.getWidth(d) / 2f), (int) ty, col);
        ctx.getMatrices().pop();
    }

    /** Screenshot reminder (hiders) and the no-sneak warning, under the area arrow. */
    private static void renderBanner(DrawContext ctx, TextRenderer tr, Session s, MinecraftClient mc, int W, int y) {
        if (StageClient.selfSneakWarning(mc, s)) {
            String t = "\u26A0 You're sneaking: everyone can see you glow!";
            int w = tr.getWidth(t) + 12;
            panel(ctx, W / 2 - w / 2, y, w, 13);
            ctx.drawCenteredTextWithShadow(tr, t, W / 2, y + 3, 0xFFFFD54F);
            y += 15;
        }
        int radius = s.state.settings.spotRadius;
        if (ClientGame.spotDist >= 0 && radius > 0 && ClientGame.spotDist > radius * 0.6) {
            boolean over = ClientGame.spotDist > radius;
            String t = over ? "\u26A0 You left your hiding spot: everyone was told!"
                    : "Stay near your hiding spot: " + (int) ClientGame.spotDist + "/" + radius + "m";
            int w = tr.getWidth(t) + 12;
            panel(ctx, W / 2 - w / 2, y, w, 13);
            ctx.drawCenteredTextWithShadow(tr, t, W / 2, y + 3, over ? 0xFFFF7043 : 0xFFFFD54F);
            y += 15;
        }
        if (StageClient.bannerActive()) {
            String t = StageClient.banner;
            int w = tr.getWidth(t) + 12;
            boolean blink = (System.currentTimeMillis() / 500) % 2 == 0;
            panel(ctx, W / 2 - w / 2, y, w, 13);
            ctx.drawCenteredTextWithShadow(tr, t, W / 2, y + 3, blink ? 0xFF80DEEA : 0xFFFFFFFF);
        }
    }

    /**
     * Right side during the seek phase: from the split, seekers see which half each hider is in;
     * from stage 4, everyone sees the distance to every player.
     */
    private static void renderPlayers(DrawContext ctx, TextRenderer tr, Session s, ClientPlayerEntity self, int W, int H) {
        GameState st = s.state;
        if (st.phase != Phase.SEEK) return;
        boolean showHalf = SeekStages.active(st, SeekStages.SPLIT) && st.isSeeker(s.selfId);
        boolean showDist = SeekStages.active(st, SeekStages.NO_SNEAK);
        if (!showHalf && !showDist) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        record Row(String name, String half, double dist, int color) { }
        List<Row> rows = new ArrayList<>();
        for (PlayerEntry q : st.players) {
            if (q.id.equals(s.selfId) || q.role == Role.SPECTATOR) continue;
            boolean hiding = q.role == Role.HIDER && !q.found;
            if (!showDist && !hiding) continue;
            String half = showHalf && hiding && q.half > 0 ? "Area " + q.half : "";
            double d = -1;
            if (showDist) {
                net.minecraft.entity.player.PlayerEntity e = null;
                if (mc.world != null) for (var pl : mc.world.getPlayers()) {
                    if (pl.getUuid().equals(q.id) || pl.getGameProfile().getName().equalsIgnoreCase(q.name)) e = pl;
                }
                if (e != null) d = self.distanceTo(e);
                else if (distances.containsKey(q.id) && System.currentTimeMillis() - distancesAt < 5000) d = distances.get(q.id);
            }
            int color = q.role == Role.SEEKER ? 0xFFFF7070 : hiding ? 0xFFFFFFFF : 0xFF888888;
            rows.add(new Row(q.name, half, d, color));
        }
        if (rows.isEmpty()) return;
        if (showDist) rows.sort((a, b) -> Double.compare(a.dist < 0 ? 1e9 : a.dist, b.dist < 0 ? 1e9 : b.dist));
        String title = showDist ? "Distances" : "Hider halves";
        int nameW = tr.getWidth(title), halfW = 0, distW = 0;
        for (Row r : rows) {
            nameW = Math.max(nameW, tr.getWidth(r.name));
            halfW = Math.max(halfW, tr.getWidth(r.half));
            if (showDist) distW = Math.max(distW, tr.getWidth(r.dist < 0 ? "?" : (int) r.dist + "m"));
        }
        int w = nameW + (halfW > 0 ? halfW + 8 : 0) + (distW > 0 ? distW + 8 : 0) + 10;
        int lineH = 10, h = 15 + rows.size() * lineH;
        int x = W - w - 4, y = H / 2 - h / 2 - 10;
        panel(ctx, x, y, w, h);
        ctx.drawTextWithShadow(tr, title, x + 5, y + 3, 0xFFFFD54F);
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            int ly = y + 14 + i * lineH;
            ctx.drawTextWithShadow(tr, r.name, x + 5, ly, r.color);
            int rx = x + w - 5;
            if (showDist) {
                String d = r.dist < 0 ? "?" : (int) r.dist + "m";
                ctx.drawTextWithShadow(tr, d, rx - tr.getWidth(d), ly, 0xFFBBBBBB);
                rx -= distW + 8;
            }
            if (!r.half.isEmpty()) ctx.drawTextWithShadow(tr, r.half, rx - tr.getWidth(r.half), ly, 0xFFFFD54F);
        }
    }

    private static void renderZoneBadge(DrawContext ctx, TextRenderer tr, Session s, int W, int H) {
        if (!ClientGame.boundaryActive) return;
        Zone z = s.state.zone();
        if (z == null) return;
        boolean in = ClientGame.inside;
        String l1 = in ? "● IN AREA" : "● OUT OF AREA";
        String l2 = z.name;
        String l3 = (in ? "Edge: " : "Distance: ") + (int) ClientGame.distToEdge + "m";
        ClientPlayerEntity me = MinecraftClient.getInstance().player;
        String l4 = SeekStages.active(s.state, SeekStages.SPLIT) && me != null && z.points.size() >= 3
                ? "You: " + z.halfName(z.halfOf(me.getX(), me.getZ())) : null;
        int bw = Math.min(150, Math.max(Math.max(tr.getWidth(l1), l4 == null ? 0 : tr.getWidth(l4)), Math.max(tr.getWidth(l2), tr.getWidth(l3))) + 14);
        int bh = l4 == null ? 34 : 44;
        int bx = W - bw - 4, by = H - 60 - (bh - 34);
        panel(ctx, bx, by, bw, bh);
        ctx.fill(bx, by, bx + 3, by + bh, in ? 0xFF4CAF50 : 0xFFF44336);
        if (l4 != null) ctx.drawTextWithShadow(tr, l4, bx + 8, by + 34, 0xFFFFD54F);
        ctx.drawTextWithShadow(tr, l1, bx + 8, by + 4, in ? 0xFF81C784 : 0xFFFF5252);
        ctx.drawTextWithShadow(tr, tr.trimToWidth(l2, bw - 12), bx + 8, by + 14, 0xFFBBBBBB);
        ctx.drawTextWithShadow(tr, l3, bx + 8, by + 24, !in ? 0xFFFF5252 : ClientGame.distToEdge < 5 ? 0xFFFFEB3B : 0xFFBBBBBB);
    }

    private static void renderOutWarning(DrawContext ctx, TextRenderer tr, Session s, int W, int H) {
        if (!ClientGame.enforce || ClientGame.outTicks == 0) return;
        String t;
        if (ClientGame.outSent) {
            t = "OUT OF THE AREA: the host was notified";
        } else {
            int left = Math.max(0, s.state.settings.outGrace - ClientGame.outTicks / 20);
            t = "OUT OF THE AREA! Go back: " + left + "s";
        }
        int w = tr.getWidth(t) + 16, y = H / 2 + 24;
        ctx.fill(W / 2 - w / 2, y - 4, W / 2 + w / 2, y + 12, 0xA0400000);
        ctx.drawCenteredTextWithShadow(tr, t, W / 2, y, 0xFFFF5252);
    }

    private static int renderReveal(DrawContext ctx, TextRenderer tr, ClientPlayerEntity p, int W, int y) {
        if (System.currentTimeMillis() > revealUntil || revealName == null) return y;
        double d = Math.hypot(revealX - p.getX(), revealZ - p.getZ());
        String a = RenderUtil.arrow(p.getX(), p.getZ(), p.getYaw(), revealX, revealZ);
        String t = "⚠ " + revealName + " left the area: " + (int) d + "m " + a;
        int w = tr.getWidth(t) + 12;
        panel(ctx, W / 2 - w / 2, y, w, 13);
        ctx.drawCenteredTextWithShadow(tr, t, W / 2, y + 3, 0xFFFFAB40);
        return y + 15;
    }

    private static void renderTaunt(DrawContext ctx, TextRenderer tr, Session s, int W, int H) {
        GameState st = s.state;
        PlayerEntry me = st.player(s.selfId);
        if (me == null || me.role != Role.HIDER || me.found || st.phase != Phase.SEEK) return;
        String text = "Taunt [" + HideAndSeekClient.KEY_TAUNT.getBoundKeyLocalizedText().getString() + "]";
        HudLayout.mark(W - tr.getWidth(text) - 6, H - 72, tr.getWidth(text), 9);
        ctx.drawTextWithShadow(tr, text, W - tr.getWidth(text) - 6, H - 72, 0xFFCE93D8);
    }

    private static void renderToasts(DrawContext ctx, TextRenderer tr, int W, int y) {
        long now = System.currentTimeMillis();
        int maxW = Math.max(120, (int) (W * 0.45));
        for (Iterator<Toast> it = TOASTS.iterator(); it.hasNext(); ) {
            Toast t = it.next();
            if (now > t.until) {
                it.remove();
                continue;
            }
            String text = tr.getWidth(t.text) > maxW ? tr.trimToWidth(t.text, maxW - tr.getWidth("...")) + "..." : t.text;
            int w = tr.getWidth(text);
            int alpha = (int) Math.min(255, (t.until - now) / 4);
            int x = W - w - 6;
            HudLayout.mark(x - 3, y - 2, W - x, 12);
            ctx.fill(x - 3, y - 2, W - 3, y + 10, (Math.min(0x90, alpha) << 24));
            ctx.drawTextWithShadow(tr, text, x, y, (Math.max(alpha, 8) << 24) | (t.color & 0xFFFFFF));
            y += 13;
        }
    }
}
