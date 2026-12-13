package com.hideandseek.ui;

import com.hideandseek.game.GameState;
import com.hideandseek.game.Phase;
import com.hideandseek.game.Settings;
import com.hideandseek.map.*;
import com.hideandseek.net.Msg;
import com.hideandseek.net.Session;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.List;
import java.util.Map;

/** Click an area on the map (or in the numbered list) to vote for it / pick it. Also a plain map viewer. */
public class AreaPickerScreen extends com.hideandseek.compat.CompatScreen {
    private final Screen parent;
    private final MapView view = new MapView();
    private boolean fitted;
    private int myVote = -1;
    private int seenVersion = -1;
    private int listScroll;
    private double pressX, pressY;
    private boolean dragging;

    public AreaPickerScreen(Screen parent) {
        super(Text.literal("Area map"));
        this.parent = parent;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private List<Zone> zones() {
        Session s = Session.get();
        if (s != null) return s.state.zones;
        MapPack p = PackManager.getActive();
        return p == null ? List.of() : p.zones;
    }

    private String packName() {
        Session s = Session.get();
        if (s != null) return s.state.packName;
        MapPack p = PackManager.getActive();
        return p == null ? null : p.name;
    }

    private boolean picking() {
        Session s = Session.get();
        return s != null && s.state.phase == Phase.PICK_AREA && s.state.settings.pickMode != Settings.PickMode.RANDOM;
    }

    @Override
    protected void init() {
        int panelW = Math.min(170, width / 3);
        view.setBounds(6, 32, width - panelW - 18, height - 44);
        if (!fitted) {
            fitted = view.fit(zones());
            if (!fitted && client != null && client.player != null) view.centerOn(client.player.getX(), client.player.getZ());
        }
        int px = width - panelW - 6;
        List<Zone> zones = zones();
        int rows = Math.max(1, (height - 66) / 22);
        listScroll = Math.max(0, Math.min(listScroll, zones.size() - rows));
        Session s = Session.get();
        for (int i = listScroll; i < Math.min(zones.size(), listScroll + rows); i++) {
            Zone z = zones.get(i);
            String label = z.label();
            if (s != null && s.state.settings.pickMode == Settings.PickMode.VOTE && s.state.phase == Phase.PICK_AREA) {
                label += " (" + s.state.votesFor(z.id) + ")";
            }
            ButtonWidget b = ButtonWidget.builder(Text.literal(textRenderer.trimToWidth(label, panelW - 8)), btn -> choose(z))
                    .dimensions(px, 32 + (i - listScroll) * 22, panelW, 20).build();
            b.active = picking() || s == null || s.state.phase != Phase.PICK_AREA;
            addDrawableChild(b);
        }
        int by = height - 52;
        addDrawableChild(ButtonWidget.builder(Text.literal("Close"), b -> close())
                .dimensions(px, height - 28, panelW, 20).build());
    }

    private void choose(Zone z) {
        Session s = Session.get();
        if (!picking()) {
            double[] c = z.center();
            view.centerOn(c[0], c[1]);
            return;
        }
        if (s.state.settings.pickMode == Settings.PickMode.HOST) {
            if (s.isHost) s.host.pickZone(z.id);
            else Hud.toast("The host picks the area this round.", 0xFFFFFFFF);
        } else {
            myVote = z.id;
            s.request(Msg.VOTE, Map.of("zone", z.id));
        }
    }

    @Override
    public void tick() {
        Session s = Session.get();
        if (s != null && s.stateVersion != seenVersion) {
            seenVersion = s.stateVersion;
            clearAndInit();
        }
    }

    @Override
    protected void drawBehind(DrawContext ctx, int mouseX, int mouseY, float delta) {
        Session s = Session.get();
        List<Zone> zones = zones();
        view.beginClip(ctx);
        view.renderBase(ctx, PackManager.tiles(packName()));
        Zone hover = view.contains(mouseX, mouseY) ? view.zoneAt(zones, mouseX, mouseY) : null;
        int selected = s != null && s.state.zoneId >= 0 ? s.state.zoneId : myVote;
        view.renderZones(ctx, textRenderer, zones, hover == null ? -1 : hover.id, selected, z -> {
            String l = z.label();
            if (s != null && s.state.phase == Phase.PICK_AREA && s.state.settings.pickMode == Settings.PickMode.VOTE) {
                int v = s.state.votesFor(z.id);
                if (v > 0) l += " \u2605" + v;
            }
            return l;
        });
        if (s != null && com.hideandseek.game.SeekStages.active(s.state, com.hideandseek.game.SeekStages.SPLIT)) {
            Zone z = s.state.zone();
            if (z != null && z.points.size() >= 3) view.renderSplit(ctx, textRenderer, z);
        }
        if (s != null) renderSeekers(ctx, s);
        if (s != null) renderTasks(ctx, s);
        if (s != null) com.hideandseek.game.RevealMap.render(ctx, textRenderer, view, s);
        view.renderSelf(ctx);
        view.endClip(ctx);
    }

    /** Checkpoints, capture zone, seeker beacon and the shrinking circle on the map. */
    private void renderTasks(DrawContext ctx, Session s) {
        GameState st = s.state;
        if (st.phase != Phase.SEEK) return;
        for (int i = 0; i < st.beacons.size(); i++) {
            double[] b = st.beacons.get(i);
            view.renderMarker(ctx, textRenderer, b[0], b[1], "\uD83D\uDEA9 " + (i + 1), com.hideandseek.game.TaskClient.visited(i) ? 0xFF66BB6A : 0xFFFFD54F);
        }
        if (st.capture != null) {
            RenderUtil.ring(ctx, (float) view.sx(st.capture[0]), (float) view.sy(st.capture[1]),
                    (float) (view.sx(st.capture[0] + st.capture[2]) - view.sx(st.capture[0])), 2, 0xFFFFB300);
        }
        if (st.seekerBeacon != null && st.isSeeker(s.selfId)) {
            view.renderMarker(ctx, textRenderer, st.seekerBeacon[0], st.seekerBeacon[1], "Beacon", 0xFFEF5350);
        }
        double[] c = st.shrinkCenter();
        if (c != null) {
            double r = st.shrinkRadius(s.hostNow());
            RenderUtil.ring(ctx, (float) view.sx(c[0]), (float) view.sy(c[1]), (float) (view.sx(c[0] + r) - view.sx(c[0])), 2, 0xFFFF5252);
        }
    }

    /** Seekers as red dots (host setting): live position when they're nearby, else the host's last report. */
    private void renderSeekers(DrawContext ctx, Session s) {
        GameState st = s.state;
        if (!st.settings.seekersOnMap || (st.phase != Phase.HIDE && st.phase != Phase.SEEK)) return;
        for (com.hideandseek.game.PlayerEntry q : st.players) {
            if (q.role != com.hideandseek.game.Role.SEEKER || q.id.equals(s.selfId)) continue;
            double x, z;
            net.minecraft.entity.player.PlayerEntity e = null;
            if (client != null && client.world != null) for (var pl : client.world.getPlayers()) {
                if (pl.getUuid().equals(q.id) || pl.getGameProfile().getName().equalsIgnoreCase(q.name)) e = pl;
            }
            if (e != null) {
                x = e.getX();
                z = e.getZ();
            } else if (q.pos != null) {
                x = q.pos[0];
                z = q.pos[2];
            } else {
                continue;
            }
            view.renderMarker(ctx, textRenderer, x, z, q.name, 0xFFFF5252);
        }
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        Session s = Session.get();
        String header;
        String sub = null;
        if (s == null) {
            header = "Map: " + (packName() == null ? "no pack selected" : packName()) + " (your own map pack)";
        } else {
            sub = s.isHost ? "Map: " + s.state.packName + " (your map, shared with everyone)"
                    : "Map: " + s.state.packName + " (shared by the host, " + s.state.hostName + ")";
            GameState st = s.state;
            if (st.phase == Phase.PICK_AREA) {
                String mode = switch (st.settings.pickMode) {
                    case VOTE -> myVote >= 0 && st.zoneById(myVote) != null
                            ? "Your vote: " + st.zoneById(myVote).name + " (click another to change)"
                            : "Vote for an area: every vote counts the same, ties are random";
                    case HOST -> s.isHost ? "Click the area to play in" : "The host is choosing the area...";
                    case RANDOM -> "Random area";
                };
                header = mode + (st.phaseEnd > 0 ? "  (" + RenderUtil.time(st.phaseEnd - s.hostNow()) + ")" : "");
            } else {
                header = st.zone() == null ? "Map: " + st.packName : "Current area: " + st.zone().label();
            }
        }
        ctx.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(header, width - 16), 8, 6, 0xFFFFFFFF);
        if (sub != null) ctx.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(sub, width - 16), 8, 18, 0xFF4FC3F7);
        if (zones().isEmpty()) {
            ctx.drawCenteredTextWithShadow(textRenderer, "This map pack has no zones yet.", view.x + view.w / 2, view.y + view.h / 2, 0xFFFF8A80);
        }
        ctx.drawTextWithShadow(textRenderer, "Drag: move  \u2022  Scroll: zoom  \u2022  Click: choose", 8, height - 10, 0xFF888888);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true;
        if (view.contains(mx, my)) {
            pressX = mx;
            pressY = my;
            dragging = true;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging) {
            view.pan(dx, dy);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging) {
            dragging = false;
            if (button == 0 && Math.hypot(mx - pressX, my - pressY) < 4) {
                Zone z = view.zoneAt(zones(), mx, my);
                if (z != null && picking()) choose(z);
            }
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    protected boolean onScroll(double mx, double my, double v) {
        if (view.contains(mx, my)) {
            view.zoomAt(mx, my, v > 0 ? 1.25 : 0.8);
            return true;
        }
        listScroll = Math.max(0, listScroll - (int) Math.signum(v));
        clearAndInit();
        return true;
    }

    @Override
    public void close() {
        if (client != null) client.setScreen(parent);
    }
}
