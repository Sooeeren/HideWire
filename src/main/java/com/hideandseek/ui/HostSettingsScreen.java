package com.hideandseek.ui;

import com.hideandseek.game.SeekStages;
import com.hideandseek.game.Settings;
import com.hideandseek.net.Session;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Game rules the host can change between rounds, on a few pages. */
public class HostSettingsScreen extends com.hideandseek.compat.CompatScreen {
    private static final String[] PAGES = {"Round", "Seeking", "Events", "Extras", "Mode", "Presets"};
    private static int page;
    private final Screen parent;

    /** Opens straight on the presets page (from the mod settings). */
    public static HostSettingsScreen presets(Screen parent) {
        page = 5;
        return new HostSettingsScreen(parent);
    }

    public HostSettingsScreen(Screen parent) {
        super(Text.literal("Game settings"));
        this.parent = parent;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private Settings cfg() {
        Session s = Session.get();
        return s == null ? new Settings() : s.state.settings;
    }

    static String secs(int s) {
        return s % 60 == 0 && s >= 60 ? (s / 60) + "m" : s >= 60 ? (s / 60) + "m" + (s % 60) + "s" : s + "s";
    }

    // ------------------------------------------------------------------ entries

    private record Entry(String text, Runnable action, String tip) { }

    private final List<Entry> entries = new ArrayList<>();

    private void add(String text, Runnable action, String tip) {
        entries.add(new Entry(text, action, tip));
    }

    private void add(String text, Runnable action) {
        add(text, action, null);
    }

    private void toggle(String label, boolean on, Consumer<Boolean> set, String tip) {
        add(label + ": " + (on ? "On" : "Off"), () -> set.accept(!on), tip);
    }

    private void cycleInt(String label, int[] values, Supplier<Integer> get, Consumer<Integer> set, boolean asTime, String zeroText, String tip) {
        int cur = get.get();
        String v = cur == 0 && zeroText != null ? zeroText : asTime ? secs(cur) : String.valueOf(cur);
        add(label + ": " + v, () -> {
            int idx = 0;
            for (int i = 0; i < values.length; i++) if (values[i] == cur) idx = i + 1;
            set.accept(values[idx % values.length]);
        }, tip);
    }

    private static <E extends Enum<E>> E next(E cur) {
        E[] all = cur.getDeclaringClass().getEnumConstants();
        return all[(cur.ordinal() + 1) % all.length];
    }

    private void changed() {
        Session s = Session.get();
        if (s != null && s.host != null) s.host.markDirty();
        clearAndInit();
    }

    // ------------------------------------------------------------------ pages

    private void pageRound(Settings c) {
        cycleInt("Hide time", new int[]{30, 45, 60, 90, 120, 180, 240, 300}, () -> c.hideSeconds, v -> c.hideSeconds = v, true, null, null);
        cycleInt("Seek time", new int[]{180, 300, 600, 900, 1200, 1500, 1800, 2400}, () -> c.seekSeconds, v -> c.seekSeconds = v, true, null, null);
        add("Area pick: " + switch (c.pickMode) {
            case VOTE -> "Everyone votes";
            case HOST -> "Host picks";
            case RANDOM -> "Random wheel";
        }, () -> c.pickMode = next(c.pickMode));
        cycleInt("Vote time", new int[]{15, 20, 30, 45, 60}, () -> c.voteSeconds, v -> c.voteSeconds = v, true, null, null);
        add("Travel phase: " + (c.gather ? "On" : "Off"), () -> c.gather = !c.gather);
        cycleInt("Travel time", new int[]{0, 30, 45, 60, 90, 120, 180}, () -> c.travelSeconds, v -> c.travelSeconds = v, true, "Host starts", null);
        cycleInt("Seekers", new int[]{1, 2, 3}, () -> c.seekers, v -> c.seekers = v, false, null,
                "The wheel spins once per seeker. Always leaves at least one hider.");
        add("Seeker odds: " + (c.fairOdds ? "Fair (rise each round)" : "Equal"), () -> c.fairOdds = !c.fairOdds);
        add("Same seeker twice: " + (c.excludeLastSeeker ? "No" : "Allowed"), () -> c.excludeLastSeeker = !c.excludeLastSeeker);
        add("Host plays: " + (c.hostPlays ? "Yes" : "No (referee)"), () -> c.hostPlays = !c.hostPlays,
                "The host's game knows where every hider is. For serious rounds, let the host be a referee who doesn't play.");
        toggle("Ready check", c.readyCheck, v -> c.readyCheck = v, "Everyone presses Ready in the lobby before the round can start.");
    }

    private void pageSeeking(Settings c) {
        toggle("Tag ball (seeker, R)", c.tagBall, v -> c.tagBall = v, null);
        cycleInt("Tag balls", new int[]{0, 1, 2, 3, 5, 8}, () -> c.ballAmmo, v -> c.ballAmmo = v, false, "Unlimited",
                "How many balls a seeker holds. Used balls come back one at a time.");
        cycleInt("Ball recharge", new int[]{5, 10, 15, 20, 30, 45, 60}, () -> c.ballRecharge, v -> c.ballRecharge = v, true, null, null);
        cycleInt("Forced taunt every", new int[]{0, 60, 90, 120, 180, 300}, () -> c.forcedTauntEvery, v -> c.forcedTauntEvery = v, true, "Off", null);
        toggle("Taunt points", c.tauntPoints, v -> c.tauntPoints = v, "Taunts score points: louder taunts and a closer seeker score more.");
        cycleInt("Out-of-area grace", new int[]{3, 5, 10, 15, 20, 30}, () -> c.outGrace, v -> c.outGrace = v, true, null, null);
        add("Out of area: " + switch (c.outPenalty) {
            case WARN -> "Warn only";
            case REVEAL -> "Reveal to seeker";
            case FOUND -> "Counts as found";
        }, () -> c.outPenalty = next(c.outPenalty));
        cycleInt("Hiding spot radius", new int[]{0, 5, 10, 15, 20, 30, 50}, () -> c.spotRadius, v -> c.spotRadius = v, false, "Off", null);
        toggle("Seekers on the map", c.seekersOnMap, v -> c.seekersOnMap = v, null);
        toggle("Found players spectate", c.spectate, v -> c.spectate = v,
                "Found players see every hider outlined and can watch other players (arrow keys).");
    }

    private void pageExtras(Settings c) {
        add("Powerups: " + switch (c.powerups) {
            case OFF -> "Off";
            case TASKS -> "From tasks only";
            case TIMED -> "Every " + secs(c.powerupEvery) + " + tasks";
        }, () -> c.powerups = next(c.powerups), "Hiders and seekers get powerups to use with V.");
        cycleInt("Powerup every", new int[]{60, 90, 120, 180, 240, 300}, () -> c.powerupEvery, v -> c.powerupEvery = v, true, null, null);
        cycleInt("Coins", new int[]{0, 5, 10, 15, 20, 30}, () -> c.coins, v -> c.coins = v, false, "Off",
                "Coins scattered around the area. Hiders pick them up for points; seekers see who has how many.");
        toggle("Wiring puzzle", c.puzzle, v -> c.puzzle = v,
                "Hiders can solve a short puzzle (J) for points and a powerup, but can't see around them and make noise while doing it.");
        cycleInt("Checkpoints", new int[]{2, 3, 4, 5, 6}, () -> c.checkpoints, v -> c.checkpoints = v, false, null,
                "How many checkpoints the checkpoint event places. Hiders must reach half of them.");
        cycleInt("Checkpoint time", new int[]{45, 60, 90, 120, 180}, () -> c.checkpointSeconds, v -> c.checkpointSeconds = v, true, null, null);
    }

    private void pageMode(Settings c) {
        add("Mode: " + switch (c.mode) {
            case NORMAL -> "Normal (found = out)";
            case INFECTION -> "Infection (found = seeker)";
            case SARDINES -> "Sardines (one hides)";
            case TEAMS -> "Teams (red vs blue)";
            case HOT_POTATO -> "Hot potato (tag = swap)";
        }, () -> c.mode = next(c.mode), switch (c.mode) {
            case NORMAL -> "Found hiders are out and watch.";
            case INFECTION -> "Found hiders become seekers.";
            case SARDINES -> "One player hides, everyone else seeks. Whoever finds them hides with them. The last seeker loses.";
            case TEAMS -> "Two teams hide at once and hunt each other. Tagging scores points.";
            case HOT_POTATO -> "Tagging a hider makes them the seeker and you a hider. Whoever is seeker when time runs out loses.";
        });
        toggle("Prop hunt disguises", c.props, v -> c.props = v,
                "Hiders pick a block or animal (P) and everyone with the mod sees them as that. Hitboxes stay the same.");
        toggle("Disguise as anything", c.propsAny, v -> c.propsAny = v,
                "With prop hunt on: hiders can pick ANY block or mob, ender dragon included, with a search box. "
                        + "Off: a short list of common blocks and animals.");
        toggle("Shrinking zone", c.shrink, v -> c.shrink = v,
                "A circle around the area shrinks during the seek phase. Outside it counts as out of the area.");
        cycleInt("Zone shrinks to", new int[]{20, 30, 40, 50, 60}, () -> c.shrinkTo, v -> c.shrinkTo = v, false, null,
                "How big the circle is at the end, in percent of the start.");
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void init() {
        entries.clear();
        Settings c = cfg();
        // page tabs
        int tabW = Math.min(70, (width - 20) / PAGES.length - 2);
        int tx = width / 2 - (PAGES.length * (tabW + 2)) / 2;
        for (int i = 0; i < PAGES.length; i++) {
            final int idx = i;
            ButtonWidget b = ButtonWidget.builder(Text.literal(PAGES[i]), btn -> {
                page = idx;
                clearAndInit();
            }).dimensions(tx + i * (tabW + 2), 24, tabW, 18).build();
            b.active = i != page;
            addDrawableChild(b);
        }
        int top = 48;
        switch (page) {
            case 0 -> pageRound(c);
            case 1 -> pageSeeking(c);
            case 2 -> {
                initEvents(c, top);
                done();
                return;
            }
            case 3 -> pageExtras(c);
            case 4 -> pageMode(c);
            default -> {
                initPresets(c, top);
                done();
                return;
            }
        }
        if (page == 0) add("Wheel picture: " + (c.wheelImage == null ? "None" : c.wheelImage) + "...",
                () -> client.setScreen(new WheelSettingsScreen(this)));
        layoutEntries(top);
        done();
    }

    private void layoutEntries(int top) {
        int bw = Math.min(190, (width - 24) / 2);
        int rows = (entries.size() + 1) / 2;
        int rowH = Math.max(21, Math.min(24, (height - top - 34) / Math.max(1, rows)));
        for (int i = 0; i < entries.size(); i++) {
            Entry en = entries.get(i);
            int col = i % 2, r = i / 2;
            int x = width / 2 - bw - 3 + col * (bw + 6);
            int y = top + r * rowH;
            ButtonWidget b = ButtonWidget.builder(Text.literal(en.text), btn -> {
                en.action.run();
                changed();
            }).dimensions(x, y, bw, 20).build();
            if (en.tip != null) b.setTooltip(Tooltip.of(Text.literal(en.tip)));
            addDrawableChild(b);
        }
    }

    private void done() {
        addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> close())
                .dimensions(width / 2 - 75, height - 28, 150, 20).build());
    }

    /** Events page: every event on/off, its place in the order, and how they're run. */
    private void initEvents(Settings c, int top) {
        int bw = Math.min(190, (width - 24) / 2);
        int x = width / 2 - bw - 3, x2 = width / 2 + 3;
        int y = top;
        ButtonWidget on = ButtonWidget.builder(Text.literal("Seek events: " + (c.seekStages ? "On" : "Off")), b -> {
            c.seekStages = !c.seekStages;
            changed();
        }).dimensions(x, y, bw, 20).build();
        addDrawableChild(on);
        int[] every = {30, 60, 120, 180, 240, 300, 420, 600};
        addDrawableChild(ButtonWidget.builder(Text.literal("Every: " + secs(c.eventSeconds)), b -> {
            int idx = 0;
            for (int i = 0; i < every.length; i++) if (every[i] == c.eventSeconds) idx = i + 1;
            c.eventSeconds = every[idx % every.length];
            changed();
        }).dimensions(x2, y, bw, 20).build());
        y += 23;
        addDrawableChild(ButtonWidget.builder(Text.literal("Order: " + (c.randomEvents ? "Random pick" : "As listed")), b -> {
            c.randomEvents = !c.randomEvents;
            changed();
        }).dimensions(x, y, bw, 20).tooltip(Tooltip.of(Text.literal("Random pick: each round runs a random selection of the events that are on."))).build());
        ButtonWidget count = ButtonWidget.builder(Text.literal("Events per round: " + c.eventCount), b -> {
            c.eventCount = c.eventCount % 8 + 1;
            changed();
        }).dimensions(x2, y, bw, 20).build();
        count.active = c.randomEvents;
        addDrawableChild(count);
        y += 27;
        // one row per event: enabled ones first in their order, then the rest
        List<Integer> order = new ArrayList<>(c.events);
        for (int ev : SeekStages.ALL) if (!order.contains(ev)) order.add(ev);
        int rowH = Math.max(17, Math.min(21, (height - y - 34) / order.size()));
        int wide = Math.min(300, width - 40);
        int rx = width / 2 - wide / 2;
        for (int ev : order) {
            boolean enabled = c.events.contains(ev);
            int pos = c.events.indexOf(ev);
            String label = (enabled ? (pos + 1) + ". " : "      ") + SeekStages.name(ev) + ": " + (enabled ? "On" : "Off");
            addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> {
                if (c.events.contains(ev)) c.events.remove((Integer) ev);
                else c.events.add(ev);
                changed();
            }).dimensions(rx, y, wide - 44, rowH - 2).tooltip(Tooltip.of(Text.literal(SeekStages.describe(ev)))).build());
            ButtonWidget up = ButtonWidget.builder(Text.literal("▲"), b -> {
                int i = c.events.indexOf(ev);
                if (i > 0) {
                    c.events.remove(i);
                    c.events.add(i - 1, ev);
                    changed();
                }
            }).dimensions(rx + wide - 42, y, 20, rowH - 2).build();
            up.active = enabled && pos > 0;
            addDrawableChild(up);
            ButtonWidget down = ButtonWidget.builder(Text.literal("▼"), b -> {
                int i = c.events.indexOf(ev);
                if (i >= 0 && i < c.events.size() - 1) {
                    c.events.remove(i);
                    c.events.add(i + 1, ev);
                    changed();
                }
            }).dimensions(rx + wide - 20, y, 20, rowH - 2).build();
            down.active = enabled && pos < c.events.size() - 1;
            addDrawableChild(down);
            y += rowH;
        }
    }

    /** Presets page: built-in rule sets and the host's own saved ones. */
    private void initPresets(Settings c, int top) {
        int bw = Math.min(190, (width - 24) / 2);
        int x = width / 2 - bw - 3, x2 = width / 2 + 3;
        // built-in presets: two narrow columns, so all of them fit
        int half = (bw - 3) / 2, rows = (Presets.BUILT_IN.size() + 1) / 2;
        for (int i = 0; i < Presets.BUILT_IN.size(); i++) {
            String name = Presets.BUILT_IN.get(i);
            int bx = x + (i / rows) * (half + 3), by = top + (i % rows) * 23;
            addDrawableChild(ButtonWidget.builder(Text.literal(name), b -> {
                Presets.apply(c, Presets.builtIn(name));
                Hud.toast("Loaded the " + name + " preset.", 0xFF81C784);
                changed();
            }).dimensions(bx, by, half, 20).tooltip(Tooltip.of(Text.literal(Presets.describe(name)))).build());
        }
        int sy = top;
        for (String name : Presets.savedNames()) {
            if (sy > height - 60) break;
            addDrawableChild(ButtonWidget.builder(Text.literal("Load: " + name), b -> {
                Settings p = Presets.load(name);
                if (p != null) {
                    Presets.apply(c, p);
                    Hud.toast("Loaded your preset " + name + ".", 0xFF81C784);
                }
                changed();
            }).dimensions(x2, sy, bw - 24, 20).build());
            addDrawableChild(ButtonWidget.builder(Text.literal("X"), b -> {
                Presets.delete(name);
                changed();
            }).dimensions(x2 + bw - 22, sy, 22, 20).tooltip(Tooltip.of(Text.literal("Delete this preset"))).build());
            sy += 23;
        }
        addDrawableChild(ButtonWidget.builder(Text.literal("Save current settings..."), b ->
                client.setScreen(new PresetNameScreen(this, name -> {
                    Presets.save(name, c);
                    Hud.toast("Saved preset " + name + ".", 0xFF81C784);
                }))).dimensions(x2, Math.max(sy, top) + 4, bw, 20).build());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(textRenderer, "Game settings (host)", width / 2, 10, 0xFFFFFFFF);
        if (page == 5) {
            ctx.drawTextWithShadow(textRenderer, "Built in", width / 2 - Math.min(190, (width - 24) / 2) - 3, 38, 0xFFAAAAAA);
            ctx.drawTextWithShadow(textRenderer, "Your presets", width / 2 + 3, 38, 0xFFAAAAAA);
        }
    }

    @Override
    public void close() {
        if (client != null) client.setScreen(parent);
    }
}
