package com.hideandseek;

import com.hideandseek.game.Phase;
import com.hideandseek.game.Settings;
import com.hideandseek.map.MapPack;
import com.hideandseek.map.PackManager;
import com.hideandseek.net.Session;
import com.hideandseek.ui.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.text.Text;

/**
 * Test-only UI tour (-Dhideandseek.tour=host|client): opens every screen once and saves screenshots
 * named hns-tour-*.png in the run folder. Does nothing unless the property is set.
 */
public final class DevTour {
    private static int t = -1;
    private static Phase lastPhase;
    private static int phaseTicks;

    private DevTour() { }

    /** Shows the in-game HUD on top of a plain screen, so it can be checked from the title screen. */
    public static final class HudScreen extends com.hideandseek.compat.CompatScreen {
        public HudScreen() {
            super(Text.literal("HUD preview"));
        }

        @Override
        public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
            super.render(ctx, mouseX, mouseY, delta);
            Hud.render(ctx);
        }

        @Override
        public boolean shouldPause() {
            return false;
        }
    }

    private static void shot(MinecraftClient mc, String name) {
        ScreenshotRecorder.saveScreenshot(mc.runDirectory, "hns-tour-" + name + ".png", mc.getFramebuffer(),
                msg -> HideAndSeekClient.LOG.info("Tour screenshot: {}", msg.getString()));
    }

    private static void open(MinecraftClient mc, Screen s) {
        mc.setScreen(s);
    }

    public static void tick(MinecraftClient mc) {
        String mode = System.getProperty("hideandseek.tour");
        Session s = Session.get();
        if (mode == null || s == null) return;
        if (s.state.phase != lastPhase) {
            lastPhase = s.state.phase;
            phaseTicks = 0;
        }
        phaseTicks++;
        if ("client".equals(mode)) {
            if (!s.hasSnapshot()) return;
            t++;
            if (t == 200) open(mc, new LobbyScreen());
            if (t == 240) shot(mc, "lobby-client");
            if (s.state.phase == Phase.PICK_AREA && phaseTicks == 50) shot(mc, "picker-client");
            return;
        }
        // host
        if (s.state.players.size() < 2 && t < 0) return;
        t++;
        switch (t) {
            case 40 -> open(mc, new LobbyScreen());
            case 80 -> shot(mc, "lobby-host");
            case 100 -> open(mc, new HostSettingsScreen(null));
            case 140 -> shot(mc, "settings");
            case 160 -> {
                MapPack p = PackManager.getActive();
                if (p != null) open(mc, new MapEditorScreen(null, p));
            }
            case 220 -> shot(mc, "editor");
            case 225 -> open(mc, new AboutScreen(null));
            case 238 -> shot(mc, "about");
            case 250 -> {
                mc.setScreen(null);
                Settings c = s.state.settings;
                c.pickMode = Settings.PickMode.VOTE;
                c.voteSeconds = 15;
                c.gather = true;
                c.travelSeconds = 20;
                c.hideSeconds = 15;
                c.seekSeconds = 60;
                // give one player extra tickets so the odds show on the wheel
                s.state.players.get(1).tickets = 3;
                s.host.startRound();
            }
            default -> { }
        }
        if (t > 250) {
            if (s.state.phase == Phase.PICK_AREA && phaseTicks == 50) shot(mc, "picker-host");
            if (s.state.phase == Phase.GATHER && phaseTicks == 5) open(mc, new HudScreen());
            if (s.state.phase == Phase.GATHER && phaseTicks == 60) shot(mc, "hud-travel");
            if (s.state.phase == Phase.HIDE && phaseTicks == 60) shot(mc, "hud-hide");
            if (s.state.phase == Phase.SEEK && phaseTicks == 30) shot(mc, "hud-seek");
        }
    }
}
