package com.hideandseek.ui;

import com.hideandseek.game.PlayerEntry;
import com.hideandseek.game.Settings;
import com.hideandseek.game.SpinInfo;
import com.hideandseek.game.WheelArt;
import com.hideandseek.net.Session;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Random;

/** Host: pick a picture for the wheel from config/hideandseek/wheel/ and how it's drawn. */
public class WheelSettingsScreen extends com.hideandseek.compat.CompatScreen {
    private static final int MAX_LISTED = 8;
    private final Screen parent;
    private String error;
    private int listed;

    public WheelSettingsScreen(Screen parent) {
        super(Text.literal("Wheel picture"));
        this.parent = parent;
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private static Session hostSession() {
        Session s = Session.get();
        return s != null && s.isHost ? s : null;
    }

    @Override
    protected void init() {
        Session s = hostSession();
        int bw = 200, x = width / 2 - bw / 2, y = 52;
        if (s != null) {
            Settings c = s.state.settings;
            List<String> files = new ArrayList<>();
            files.add(null);
            List<String> found = WheelArt.images();
            listed = found.size();
            files.addAll(found.subList(0, Math.min(MAX_LISTED, found.size())));
            for (String f : files) {
                boolean on = Objects.equals(f, c.wheelImage);
                String label = (on ? "✔ " : "") + (f == null ? "No picture (plain colors)" : f);
                addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> {
                    error = WheelArt.select(c, f);
                    if (s.host != null) s.host.markDirty();
                    clearAndInit();
                }).dimensions(x, y, bw, 20).build());
                y += 22;
            }
            y += 4;
            addDrawableChild(ButtonWidget.builder(Text.literal("Style: " + (c.wheelStyle == Settings.WheelStyle.REPEAT
                    ? "Repeat in every slice" : "Whole wheel")), b -> {
                c.wheelStyle = c.wheelStyle == Settings.WheelStyle.REPEAT ? Settings.WheelStyle.WHOLE : Settings.WheelStyle.REPEAT;
                WheelArt.remember(c.wheelImage, c.wheelStyle);
                if (s.host != null) s.host.markDirty();
                clearAndInit();
            }).dimensions(x, y, bw, 20).build());
        }
        int by = height - 28;
        addDrawableChild(ButtonWidget.builder(Text.literal("Open folder"), b -> {
            WheelArt.images(); // creates the folder
            Util.getOperatingSystem().open(WheelArt.dir().toFile());
        }).dimensions(width / 2 - 154, by, 100, 20).build());
        ButtonWidget preview = ButtonWidget.builder(Text.literal("Preview"), b -> {
            if (client != null) client.setScreen(new WheelScreen(previewSpin(), this));
        }).dimensions(width / 2 - 50, by, 100, 20).build();
        preview.active = s != null;
        addDrawableChild(preview);
        addDrawableChild(ButtonWidget.builder(Text.literal("Done"), b -> close())
                .dimensions(width / 2 + 54, by, 100, 20).build());
    }

    /** The room's players on an example wheel (padded so there are a few slices). */
    private static SpinInfo previewSpin() {
        List<String> names = new ArrayList<>();
        Session s = Session.get();
        if (s != null) for (PlayerEntry p : s.state.players) names.add(p.name);
        String[] fill = {"Alex", "Steve", "Sunny", "Kai", "Noor", "Efe"};
        for (int i = 0; names.size() < 4; i++) names.add(fill[i]);
        return SpinInfo.create("seeker", names, 0, 0, 1000, new Random());
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        ctx.drawCenteredTextWithShadow(textRenderer, "Wheel picture (host)", width / 2, 12, 0xFFFFFFFF);
        if (hostSession() == null) {
            ctx.drawCenteredTextWithShadow(textRenderer, "Only the host of a room can pick the wheel picture.", width / 2, 60, 0xFFAAAAAA);
            return;
        }
        ctx.drawCenteredTextWithShadow(textRenderer, "Put PNG pictures in the wheel folder, then pick one. Everyone in the room sees it.",
                width / 2, 28, 0xFFAAAAAA);
        String info = error != null ? error
                : listed == 0 ? "The folder is empty: click Open folder and add a PNG."
                : listed > MAX_LISTED ? "Showing the first " + MAX_LISTED + " of " + listed + " pictures." : null;
        if (info != null) ctx.drawCenteredTextWithShadow(textRenderer, info, width / 2, 40, error != null ? 0xFFFF5555 : 0xFFFFD54F);
    }

    @Override
    public void close() {
        if (client != null) client.setScreen(parent);
    }
}
