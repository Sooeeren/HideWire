package com.hideandseek.ui;

import com.hideandseek.game.Settings;
import com.hideandseek.net.Session;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** Game rules the host can change between rounds. */
public class HostSettingsScreen extends com.hideandseek.compat.CompatScreen {
    private final Screen parent;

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

    private static String secs(int s) {
        return s % 60 == 0 && s >= 60 ? (s / 60) + "m" : s >= 60 ? (s / 60) + "m" + (s % 60) + "s" : s + "s";
    }

    private int row;

    private void cycleInt(String label, int[] values, Supplier<Integer> get, Consumer<Integer> set, boolean asTime, String zeroText) {
        int cur = get.get();
        String v = cur == 0 && zeroText != null ? zeroText : asTime ? secs(cur) : String.valueOf(cur);
        add(label + ": " + v, () -> {
            int idx = 0;
            for (int i = 0; i < values.length; i++) if (values[i] == cur) idx = i + 1;
            set.accept(values[idx % values.length]);
        });
    }

    private static final int COUNT = 18; // number of settings buttons (keep in sync with init)

    private void add(String text, Runnable action) {
        int col = row % 2, r = row / 2;
        int bw = Math.min(190, (width - 24) / 2);
        int rows = (COUNT + 1) / 2;
        int rowH = Math.max(21, Math.min(24, (height - 30 - 34) / rows));
        int x = width / 2 - bw - 3 + col * (bw + 6);
        int y = 28 + r * rowH;
        addDrawableChild(ButtonWidget.builder(Text.literal(text), b -> {
            action.run();
            Session s = Session.get();
            if (s != null && s.host != null) s.host.markDirty();
            clearAndInit();
        }).dimensions(x, y, bw, 20).build());
        row++;
    }

    @Override
    protected void init() {
        row = 0;
        Settings c = cfg();
        add("Mode: " + (c.mode == Settings.Mode.INFECTION ? "Infection (found = seeker)" : "Normal (found = out)"),
                () -> c.mode = c.mode == Settings.Mode.NORMAL ? Settings.Mode.INFECTION : Settings.Mode.NORMAL);
        cycleInt("Hide time", new int[]{30, 45, 60, 90, 120, 180, 240, 300}, () -> c.hideSeconds, v -> c.hideSeconds = v, true, null);
        cycleInt("Seek time", new int[]{180, 300, 600, 900, 1200, 1500, 1800, 2400}, () -> c.seekSeconds, v -> c.seekSeconds = v, true, null);
        add("Area pick: " + switch (c.pickMode) {
            case VOTE -> "Everyone votes";
            case HOST -> "Host picks";
            case RANDOM -> "Random wheel";
        }, () -> c.pickMode = Settings.PickMode.values()[(c.pickMode.ordinal() + 1) % Settings.PickMode.values().length]);
        cycleInt("Vote time", new int[]{15, 20, 30, 45, 60}, () -> c.voteSeconds, v -> c.voteSeconds = v, true, null);
        add("Travel phase: " + (c.gather ? "On" : "Off"), () -> c.gather = !c.gather);
        cycleInt("Travel time", new int[]{0, 30, 45, 60, 90, 120, 180}, () -> c.travelSeconds, v -> c.travelSeconds = v, true, "Host starts");
        add("Seeker odds: " + (c.fairOdds ? "Fair (rise each round)" : "Equal"), () -> c.fairOdds = !c.fairOdds);
        add("Seek events every 5 min: " + (c.seekStages ? "On" : "Off"), () -> c.seekStages = !c.seekStages);
        add("Tag ball (seeker, R): " + (c.tagBall ? "On" : "Off"), () -> c.tagBall = !c.tagBall);
        cycleInt("Forced taunt every", new int[]{0, 60, 90, 120, 180, 300}, () -> c.forcedTauntEvery, v -> c.forcedTauntEvery = v, true, "Off");
        cycleInt("Out-of-area grace", new int[]{3, 5, 10, 15, 20, 30}, () -> c.outGrace, v -> c.outGrace = v, true, null);
        add("Out of area: " + switch (c.outPenalty) {
            case WARN -> "Warn only";
            case REVEAL -> "Reveal to seeker";
            case FOUND -> "Counts as found";
        }, () -> c.outPenalty = Settings.OutPenalty.values()[(c.outPenalty.ordinal() + 1) % Settings.OutPenalty.values().length]);
        cycleInt("Hiding spot radius", new int[]{0, 5, 10, 15, 20, 30, 50}, () -> c.spotRadius, v -> c.spotRadius = v, false, "Off");
        add("Same seeker twice: " + (c.excludeLastSeeker ? "No" : "Allowed"), () -> c.excludeLastSeeker = !c.excludeLastSeeker);
        add("Host plays: " + (c.hostPlays ? "Yes" : "No (game master)"), () -> c.hostPlays = !c.hostPlays);
        add("Seekers on the map: " + (c.seekersOnMap ? "On" : "Off"), () -> c.seekersOnMap = !c.seekersOnMap);
        add("Wheel picture: " + (c.wheelImage == null ? "None" : c.wheelImage) + "...",
                () -> client.setScreen(new WheelSettingsScreen(this)));

        addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> close())
                .dimensions(width / 2 - 75, height - 28, 150, 20).build());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(textRenderer, "Game settings (host)", width / 2, 12, 0xFFFFFFFF);
    }

    @Override
    public void close() {
        if (client != null) client.setScreen(parent);
    }
}
