package com.hideandseek.ui;

import com.hideandseek.HnsConfig;
import com.hideandseek.game.*;
import com.hideandseek.map.MapPack;
import com.hideandseek.map.PackManager;
import com.hideandseek.map.TileRecorder;
import com.hideandseek.net.Msg;
import com.hideandseek.net.Session;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.text.Text;

import java.util.List;

/** Main menu (H key): host/join a room, manage players, map packs and the round. */
public class LobbyScreen extends com.hideandseek.compat.CompatScreen {
    private TextFieldWidget codeField, brokerField, packField;
    private int seenVersion = -1;
    private int mapStatusY = -1;
    private String mapStatus = "";
    private int statusTicks;
    private boolean seenConnected;

    public LobbyScreen() {
        super(Text.literal("Hide & Seek"));
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private ButtonWidget button(String text, int x, int y, int w, ButtonWidget.PressAction action) {
        return addDrawableChild(ButtonWidget.builder(Text.literal(text), action).dimensions(x, y, w, 20).build());
    }

    @Override
    protected void init() {
        Session s = Session.get();
        if (s == null) initDisconnected();
        else initRoom(s);
        addDrawableChild(ButtonWidget.builder(Text.literal("About"), b -> client.setScreen(new AboutScreen(this)))
                .dimensions(width - 46, height - 24, 42, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Move HUD"), b -> client.setScreen(new HudLayoutScreen(this)))
                .dimensions(width - 112, height - 24, 64, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Settings"), b -> client.setScreen(new ConfigScreen(this)))
                .dimensions(width - 172, height - 24, 58, 20).build());
    }

    // ------------------------------------------------------------------ not in a room

    private void initDisconnected() {
        int cx = width / 2, w = 220, x = cx - w / 2, y = 34;
        button("Host a new room", x, y, w, b -> {
            Session.startHost();
            clearAndInit();
        });
        y += 34;
        codeField = new TextFieldWidget(textRenderer, x, y, 140, 20, Text.literal("Room code"));
        codeField.setMaxLength(12);
        codeField.setText(HnsConfig.get().lastRoom);
        addDrawableChild(codeField);
        button("Join room", x + 144, y, w - 144, b -> {
            if (codeField.getText().isBlank()) return;
            Session.join(codeField.getText());
            clearAndInit();
        });
        y += 34;
        brokerField = new TextFieldWidget(textRenderer, x, y, 170, 20, Text.literal("Relay"));
        brokerField.setMaxLength(200);
        brokerField.setText(HnsConfig.get().broker);
        addDrawableChild(brokerField);
        button("Save", x + 174, y, w - 174, b -> {
            HnsConfig.get().broker = brokerField.getText().trim();
            HnsConfig.save();
            Hud.toast("Relay saved", 0xFF81C784);
        });
        y += 34;
        initPackControls(x, y, w, true);
    }

    /** Map pack selection, creation and editing. */
    private void initPackControls(int x, int y, int w, boolean allowChange) {
        MapPack active = PackManager.getActive();
        button("Map pack: " + (active == null ? "(none)" : active.name), x, y, w, b -> {
            List<String> packs = PackManager.list();
            if (packs.isEmpty()) {
                Hud.toast("No map packs yet: type a name below and press Create.", 0xFFFFEB3B);
                return;
            }
            int idx = active == null ? -1 : packs.indexOf(active.name);
            PackManager.setActive(packs.get((idx + 1) % packs.size()));
            TileRecorder.setActive(false);
            Session s = Session.get();
            if (s != null && s.isHost && PackManager.getActive() != null) s.host.setPack(PackManager.getActive());
            clearAndInit();
        }).active = allowChange;
        y += 22;
        packField = new TextFieldWidget(textRenderer, x, y, 140, 20, Text.literal("New pack name"));
        packField.setMaxLength(32);
        addDrawableChild(packField);
        button("Create", x + 144, y, w - 144, b -> {
            String name = packField.getText().trim();
            if (name.isEmpty() || client == null) return;
            if (PackManager.load(name) != null) {
                Hud.toast("A pack with that name already exists.", 0xFFFF5555);
                return;
            }
            String server = client.getCurrentServerEntry() != null ? client.getCurrentServerEntry().address : "";
            String dim = client.world != null ? client.world.getRegistryKey().getValue().toString() : "minecraft:overworld";
            PackManager.create(name, server, dim);
            PackManager.setActive(name);
            Session s = Session.get();
            if (s != null && s.isHost) s.host.setPack(PackManager.getActive());
            clearAndInit();
        }).active = allowChange;
        y += 22;
        button("Edit map", x, y, w / 2 - 2, b -> {
            MapPack p = PackManager.getActive();
            if (p == null) {
                Hud.toast("Select or create a map pack first.", 0xFFFF5555);
                return;
            }
            client.setScreen(new MapEditorScreen(this, p));
        });
        button(TileRecorder.isActive() ? "\u25CF Recording" : "Record map", x + w / 2 + 2, y, w / 2 - 2, b -> {
            TileRecorder.toggle();
            clearAndInit();
        });
    }

    // ------------------------------------------------------------------ in a room

    // Layout of the room view: player list + action column, centered together.
    private int listX, listW, actX, actW, listTop = 46, rowH = 20;

    private void layoutRoom() {
        int col = Math.max(150, Math.min(220, (width - 30) / 2));
        listW = col;
        actW = Math.max(150, Math.min(210, (width - 30) / 2));
        int total = listW + 12 + actW;
        listX = Math.max(4, (width - total) / 2);
        actX = listX + listW + 12;
    }

    private int visibleRows() {
        return Math.max(1, (height - listTop - 34) / rowH);
    }

    /** Seekers may mark a hider as found from the menu when they're this close. */
    private static final double FIND_RANGE = 15;
    private final java.util.Map<ButtonWidget, PlayerEntry> seekerButtons = new java.util.HashMap<>();

    /** The host can mark anyone found (or undo it) during the seek phase, from anywhere. */
    private static boolean hostFound(Session s, PlayerEntry p) {
        GameState st = s.state;
        return s.isHost && st.phase == Phase.SEEK && (p.role == Role.HIDER || (p.found && !p.id.equals(st.seeker)));
    }

    /** A seeker (not the host) gets a Found button for each hider still hiding, usable within FIND_RANGE. */
    private static boolean seekerFound(Session s, PlayerEntry p) {
        GameState st = s.state;
        return !s.isHost && st.canTag(st.player(s.selfId), p);
    }

    /** Distance to that player in the world, or infinity when they aren't loaded near us. */
    private double distanceTo(PlayerEntry p) {
        if (client == null || client.world == null || client.player == null) return Double.MAX_VALUE;
        for (net.minecraft.entity.player.PlayerEntity pl : client.world.getPlayers()) {
            if (pl.getUuid().equals(p.id) || pl.getGameProfile().getName().equalsIgnoreCase(p.name)) {
                return client.player.distanceTo(pl);
            }
        }
        return Double.MAX_VALUE;
    }

    private void updateSeekerButtons() {
        for (var en : seekerButtons.entrySet()) {
            double d = distanceTo(en.getValue());
            boolean ok = d <= FIND_RANGE;
            en.getKey().active = ok;
            // out of range: just greyed out, no hint where the hider is
        }
    }

    private void initRoom(Session s) {
        mapStatusY = -1;
        seekerButtons.clear();
        if (!s.isHost) refreshMapStatus(s);
        GameState st = s.state;
        layoutRoom();
        int lx = listX, leftW = listW, rx = actX, rw = actW;
        int y = listTop;

        // player list (left): host gets Found / Kick buttons at the end of each row
        int rows = visibleRows();
        for (int i = 0; i < Math.min(rows, st.players.size()); i++) {
            PlayerEntry p = st.players.get(i);
            int py = y + i * rowH;
            int bx = lx + leftW - 1;
            if (s.isHost && !p.id.equals(st.hostId)) {
                bx -= 19;
                addDrawableChild(ButtonWidget.builder(Text.literal("X"), b -> s.host.removePlayer(p.id))
                        .dimensions(bx, py + 1, 18, 16).build());
            }
            if (hostFound(s, p)) {
                bx -= 45;
                addDrawableChild(ButtonWidget.builder(Text.literal(p.found ? "Unfind" : "Found"), b -> s.host.toggleFound(p.id))
                        .dimensions(bx, py + 1, 44, 16).build());
            } else if (seekerFound(s, p)) {
                bx -= 45;
                ButtonWidget fb = ButtonWidget.builder(Text.literal("Found"), b -> {
                    double d = distanceTo(p);
                    if (d > FIND_RANGE) {
                        Hud.toast("Get within " + (int) FIND_RANGE + " blocks of " + p.name + " first.", 0xFFFF5555);
                        return;
                    }
                    s.request(Msg.FOUND_CLAIM, java.util.Map.of("id", p.id.toString(), "name", p.name, "via", "menu"));
                }).dimensions(bx, py + 1, 44, 16).build();
                addDrawableChild(fb);
                seekerButtons.put(fb, p);
            }
        }
        if (s.isHost && st.phase == Phase.LOBBY) {
            button("Add players from tab list", lx, height - 26, leftW, b -> {
                if (client == null || client.getNetworkHandler() == null) return;
                int before = st.players.size();
                for (PlayerListEntry e : client.getNetworkHandler().getPlayerList()) {
                    s.host.addPlayer(e.getProfile().getId(), e.getProfile().getName());
                }
                Hud.toast("Added " + (st.players.size() - before) + " players (without the mod they get no HUD).", 0xFFFFFFFF);
            });
        }

        // actions (right)
        if (s.isHost) {
            switch (st.phase) {
                case LOBBY -> {
                    int notReady = 0;
                    for (PlayerEntry q : st.participants()) if (q.hasMod && !q.ready && !q.id.equals(s.selfId)) notReady++;
                    String label = "\u25B6 Start round" + (st.settings.readyCheck && notReady > 0 ? " (" + notReady + " not ready)" : "");
                    ButtonWidget start = button(label, rx, y, rw, b -> {
                        s.host.startRound();
                        if (s.state.phase != Phase.LOBBY) close(); // the wheel opens right away
                    });
                    if (st.settings.hostPlays) {
                        start.setTooltip(net.minecraft.client.gui.tooltip.Tooltip.of(Text.literal(
                                "You're playing as host: your game knows where every hider is. For serious rounds, "
                                        + "set Host plays to No (referee) in the game settings.")));
                    }
                }
                case GATHER -> button("\u25B6 Start hiding now", rx, y, rw, b -> s.host.startHiding());
                case PICK_AREA -> button("Open area map", rx, y, rw, b -> client.setScreen(new AreaPickerScreen(this)));
                default -> button("\u25A0 Stop round", rx, y, rw, b -> s.host.stopRound());
            }
            y += 22;
            if (st.phase != Phase.LOBBY && st.phase != Phase.HIDE && st.phase != Phase.SEEK && st.phase != Phase.REVEAL) {
                button("\u25A0 Stop round", rx, y, rw, b -> s.host.stopRound());
                y += 22;
            }
            button("Game settings...", rx, y, rw, b -> client.setScreen(new HostSettingsScreen(this))).active = st.phase == Phase.LOBBY;
            y += 22;
        } else {
            PlayerEntry me = st.player(s.selfId);
            if (me != null && st.phase == Phase.LOBBY && st.settings.readyCheck) {
                button(me.ready ? "\u2714 Ready (click to undo)" : "Ready", rx, y, rw, b -> s.request(Msg.READY, java.util.Map.of("ready", !me.ready)));
                y += 22;
            }
            if (me != null && me.role == Role.HIDER && !me.found && st.phase == Phase.SEEK) {
                button("I've been found", rx, y, rw, b -> s.request(Msg.SELF_FOUND, null));
                y += 22;
            }
        }
        button("Open area map", rx, y, rw, b -> client.setScreen(new AreaPickerScreen(this)));
        y += 22;
        button("Copy room code", rx, y, rw / 2 - 1, b -> {
            client.keyboard.setClipboard(s.code);
            Hud.toast("Room code copied: " + s.code, 0xFF81C784);
        });
        button("Leave room", rx + rw / 2 + 1, y, rw - rw / 2 - 1, b -> {
            s.leave();
            clearAndInit();
        });
        y += 28;
        if (s.isHost) {
            initPackControls(rx, y, rw, st.phase == Phase.LOBBY);
        } else {
            // Players use the host's map: it downloads automatically, no pack to pick here.
            mapStatusY = y + 24;
            button("Map: " + (st.packName == null ? "none yet" : st.packName) + " (from host)", rx, y, rw, b -> { }).active = false;
        }
    }

    private void refreshMapStatus(Session s) {
        String pack = s.state.packName;
        String dl = com.hideandseek.map.MapShare.progress();
        if (pack == null) mapStatus = "The host hasn't picked a map yet.";
        else if (dl != null) mapStatus = dl + "...";
        else {
            int n = com.hideandseek.map.MapShare.localTileCount(pack);
            mapStatus = n > 0 ? "\u2714 Map ready (" + n + " map images, " + s.state.zones.size() + " areas)"
                    : s.state.zones.size() + " areas (the host has no recorded map images yet)";
        }
    }

    /** Ping to the Minecraft server, from the tab list (same number for everyone). */
    private String pingText(PlayerEntry p) {
        if (client == null || client.getNetworkHandler() == null) return "\u00A78-";
        PlayerListEntry e = client.getNetworkHandler().getPlayerListEntry(p.id);
        if (e == null) e = client.getNetworkHandler().getPlayerListEntry(p.name);
        if (e == null) return "\u00A78offline";
        int ms = e.getLatency();
        String c = ms < 80 ? "\u00A7a" : ms < 160 ? "\u00A7e" : ms < 300 ? "\u00A76" : "\u00A7c";
        return c + ms + "ms\u00A7r";
    }

    @Override
    public void tick() {
        updateSeekerButtons();
        Session s = Session.get();
        if (s != null && !s.isHost && (statusTicks++ % 20 == 0)) refreshMapStatus(s);
        if (s != null && (s.stateVersion != seenVersion || s.connected != seenConnected)) {
            seenVersion = s.stateVersion;
            seenConnected = s.connected;
            if (getFocused() instanceof TextFieldWidget) return; // don't steal typing
            clearAndInit();
        }
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        Session s = Session.get();
        if (s == null) {
            ctx.drawCenteredTextWithShadow(textRenderer, "Hide & Seek", width / 2, 12, 0xFFFFD54F);
            int x = width / 2 - 110;
            ctx.drawTextWithShadow(textRenderer, "Join with a code from the host:", x, 58, 0xFFAAAAAA);
            ctx.drawTextWithShadow(textRenderer, "Relay (everyone in the room must use the same one):", x, 92, 0xFFAAAAAA);
            ctx.drawTextWithShadow(textRenderer, "Map packs:", x, 126, 0xFFAAAAAA);
            return;
        }
        GameState st = s.state;
        String head = "Room " + s.code + (s.isHost ? "  (you are the host)" : "  (host: " + (st.hostName == null ? "?" : st.hostName) + ")");
        ctx.drawCenteredTextWithShadow(textRenderer, head, width / 2, 8, 0xFFFFD54F);
        String status = s.connected ? (s.isHost || s.hasSnapshot() ? s.status : "Waiting for the host...") : s.status;
        String phase = (st.infection() ? "Infection" : "Normal") + "  \u2022  " + st.phase.label + (st.phaseEnd > 0 ? "  " + RenderUtil.time(st.phaseEnd - s.hostNow()) : "");
        ctx.drawCenteredTextWithShadow(textRenderer, status + "  \u2022  " + phase, width / 2, 20, s.connected ? 0xFFAAAAAA : 0xFFFFAA00);

        layoutRoom();
        int lx = listX, y = listTop;
        boolean lobby = st.phase == Phase.LOBBY;
        // column headers
        int pingX = lx + listW - (s.isHost ? 70 : 52);
        ctx.drawTextWithShadow(textRenderer, "Players (" + st.players.size() + ")", lx + 2, y - 11, 0xFFAAAAAA);
        String rightHead = lobby ? "ping  seeker %" : "ping";
        ctx.drawTextWithShadow(textRenderer, rightHead, Math.max(lx + 70, lx + listW - textRenderer.getWidth(rightHead) - (s.isHost ? 22 : 4)), y - 11, 0xFF777777);
        ctx.drawTextWithShadow(textRenderer, "Game", actX + 2, y - 11, 0xFFAAAAAA);

        int rows = visibleRows();
        PlayerEntry hostEntry = st.player(st.hostId);
        String hostVer = hostEntry == null ? null : hostEntry.ver;
        for (int i = 0; i < Math.min(rows, st.players.size()); i++) {
            PlayerEntry p = st.players.get(i);
            int py = y + i * rowH;
            ctx.fill(lx, py, lx + listW, py + 18, 0x50000000);
            // right side: ping (+ seeker chance in the lobby, role during a round)
            int right = lx + listW - 4 - (s.isHost && !p.id.equals(st.hostId) ? 20 : 0)
                    - (hostFound(s, p) || seekerFound(s, p) ? 45 : 0);
            String info;
            if (lobby) {
                info = (p.score > 0 ? "\u00A7e\u2605" + p.score + "\u00A7r  " : "") + pingText(p) + "  " + Math.round(st.seekerChance(p) * 100) + "%";
            } else {
                String role = switch (p.role) {
                    case SEEKER -> p.found ? "\u00A7cinfected" : "\u00A7cSEEKER";
                    case HIDER -> p.found ? "\u00A76found" : "\u00A7ahider";
                    default -> "\u00A77spectator";
                };
                String extra = (p.coins > 0 ? " \u00A76\u25CF" + p.coins : "") + (p.points > 0 ? " \u00A7e+" + p.points : "")
                        + (p.team == 1 ? " \u00A7cRED" : p.team == 2 ? " \u00A79BLUE" : "");
                info = (p.outside ? "\u00A7c\u26A0 " : "") + role + extra + " \u00A7r" + pingText(p);
            }
            int iw = textRenderer.getWidth(info);
            ctx.drawTextWithShadow(textRenderer, info, right - iw, py + 5, 0xFFDDDDDD);
            boolean oddVer = p.hasMod && p.ver != null && hostVer != null && !p.ver.equals(hostVer);
            String name = (p.id.equals(st.hostId) ? "\u2605 " : lobby && st.settings.readyCheck && p.hasMod ? (p.ready ? "\u00A7a\u2714\u00A7r " : "\u00A78\u2716\u00A7r ") : "") + p.name + (p.hasMod ? "" : " (no mod)")
                    + (oddVer ? " \u00A7c(v" + p.ver + ")" : "");
            name = textRenderer.trimToWidth(name, Math.max(20, right - iw - 6 - (lx + 4)));
            ctx.drawTextWithShadow(textRenderer, name, lx + 4, py + 5, p.hasMod ? 0xFFFFFFFF : 0xFFAAAAAA);
        }
        if (st.players.size() > rows) {
            ctx.drawTextWithShadow(textRenderer, "+" + (st.players.size() - rows) + " more", lx + 4, y + rows * rowH, 0xFF888888);
        }
        if (!s.isHost && mapStatusY >= 0) {
            ctx.drawTextWithShadow(textRenderer, textRenderer.trimToWidth(mapStatus, actW), actX, mapStatusY, 0xFFAAAAAA);
        }
        if (st.result != null && st.phase == Phase.REVEAL) {
            ctx.drawCenteredTextWithShadow(textRenderer, Tr.show(st.result), width / 2, height - 12, 0xFFE1BEE7);
        }
    }
}
