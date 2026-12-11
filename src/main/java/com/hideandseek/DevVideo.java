package com.hideandseek;

import com.hideandseek.game.Phase;
import com.hideandseek.game.PlayerEntry;
import com.hideandseek.game.Settings;
import com.hideandseek.map.MapPack;
import com.hideandseek.map.PackManager;
import com.hideandseek.net.Msg;
import com.hideandseek.net.Session;
import com.hideandseek.ui.*;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;

import java.io.File;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Test-only showcase recorder (-Dhideandseek.video=host|client). Drives the screens on a script and saves
 * one frame per tick to run/vid/ with the time in the name; VID lines in the log mark scenes and the mouse.
 * Does nothing unless the property is set.
 */
public final class DevVideo {
    private static final ExecutorService IO = Executors.newFixedThreadPool(3);
    private static final AtomicInteger PENDING = new AtomicInteger();
    private static int t = -1, phaseTicks;
    private static Phase lastPhase;
    private static boolean capturing, voted;
    private static final ArrayDeque<Step> steps = new ArrayDeque<>();
    private static Step cur;
    private static int stepT;
    private static double cx = 300, cy = 200; // fake mouse, gui coordinates

    private DevVideo() { }

    private record Step(String kind, double x0, double y0, double x1, double y1, int ticks, int button) { }

    private static void log(String s) {
        HideAndSeekClient.LOG.info("VID {} {}", System.currentTimeMillis(), s);
    }

    private static void mark(String scene) {
        log("MARK " + scene);
    }

    private static void capture(MinecraftClient mc) {
        if (PENDING.get() > 24) return;
        NativeImage img = ScreenshotRecorder.takeScreenshot(mc.getFramebuffer());
        File dir = new File(mc.runDirectory, "vid");
        dir.mkdirs();
        File f = new File(dir, "f-" + System.currentTimeMillis() + ".png");
        PENDING.incrementAndGet();
        IO.submit(() -> {
            try {
                img.writeTo(f);
            } catch (Exception e) {
                HideAndSeekClient.LOG.warn("frame write failed", e);
            } finally {
                img.close();
                PENDING.decrementAndGet();
            }
        });
    }

    // --- scripted mouse ---
    private static void moveTo(double x, double y, int ticks) {
        steps.add(new Step("move", 0, 0, x, y, ticks, 0));
    }

    private static void click(double x, double y) {
        moveTo(x, y, 12);
        steps.add(new Step("click", x, y, x, y, 6, 0));
    }

    private static void drag(double x0, double y0, double x1, double y1, int ticks) {
        moveTo(x0, y0, 12);
        steps.add(new Step("drag", x0, y0, x1, y1, ticks, 0));
    }

    private static void pause(int ticks) {
        steps.add(new Step("wait", 0, 0, 0, 0, ticks, 0));
    }

    private static void runMouse(MinecraftClient mc) {
        if (cur == null) {
            cur = steps.poll();
            stepT = 0;
            if (cur == null) return;
            if (cur.kind.equals("move")) cur = new Step("move", cx, cy, cur.x1, cur.y1, cur.ticks, 0);
        }
        Screen sc = mc.currentScreen;
        float k = Math.min(1f, (stepT + 1) / (float) cur.ticks);
        float e = k * k * (3 - 2 * k); // smoothstep
        switch (cur.kind) {
            case "move" -> {
                cx = cur.x0 + (cur.x1 - cur.x0) * e;
                cy = cur.y0 + (cur.y1 - cur.y0) * e;
            }
            case "click" -> {
                if (stepT == 0 && sc != null) {
                    log("DOWN " + cx + " " + cy);
                    sc.mouseClicked(cx, cy, 0);
                    sc.mouseReleased(cx, cy, 0);
                }
            }
            case "drag" -> {
                if (stepT == 0 && sc != null) {
                    log("DOWN " + cx + " " + cy);
                    sc.mouseClicked(cx, cy, 0);
                }
                double nx = cur.x0 + (cur.x1 - cur.x0) * e, ny = cur.y0 + (cur.y1 - cur.y0) * e;
                if (sc != null && stepT > 0) sc.mouseDragged(nx, ny, 0, nx - cx, ny - cy);
                cx = nx;
                cy = ny;
                if (k >= 1f && sc != null) {
                    sc.mouseReleased(cx, cy, 0);
                    log("UP " + cx + " " + cy);
                }
            }
            default -> { }
        }
        stepT++;
        if (stepT >= cur.ticks) cur = null;
    }

    private static void scriptEditor(MapEditorScreen ed) {
        double[] b = ed.demoButton("Circ");
        click(b[0], b[1]);
        pause(6);
        drag(ed.demoSx(205), ed.demoSy(190), ed.demoSx(235), ed.demoSy(190), 26);
        pause(14);
        b = ed.demoButton("Rect");
        click(b[0], b[1]);
        pause(6);
        drag(ed.demoSx(155), ed.demoSy(25), ed.demoSx(250), ed.demoSy(140), 26);
        pause(10);
        b = ed.demoButton("Select");
        click(b[0], b[1]);
        pause(16);
        // turn the rectangle into an L: add a corner on the right edge, move the bottom-right corner, pull the new edge in
        drag(ed.demoSx(250), ed.demoSy(82.5), ed.demoSx(250), ed.demoSy(83), 8);
        pause(8);
        drag(ed.demoSx(250), ed.demoSy(140), ed.demoSx(200), ed.demoSy(140), 22);
        pause(8);
        drag(ed.demoSx(225), ed.demoSy(111.5), ed.demoSx(200), ed.demoSy(83), 22);
        pause(14);
        // move the whole area
        drag(ed.demoSx(175), ed.demoSy(50), ed.demoSx(165), ed.demoSy(45), 24);
        pause(20);
    }

    public static void tick(MinecraftClient mc) {
        String mode = System.getProperty("hideandseek.video");
        Session s = Session.get();
        if (mode == null || s == null) return;
        if (s.state.phase != lastPhase) {
            lastPhase = s.state.phase;
            phaseTicks = 0;
            mark("phase " + lastPhase);
        }
        phaseTicks++;
        if ("client".equals(mode)) {
            if (!s.hasSnapshot()) return;
            t++;
            if (t == 60) open(mc, new LobbyScreen());
            if (t == 80) { capturing = true; mark("client-lobby"); }
            if (t == 150) { capturing = false; mark("client-lobby-end"); }
            if (s.state.phase == Phase.PICK_AREA) {
                if (phaseTicks == 5) { capturing = true; mark("client-picker"); }
                if (phaseTicks == 70) s.request(Msg.VOTE, Map.of("zone", 3));
            } else if (capturing && t > 150) {
                capturing = false;
                mark("client-picker-end");
            }
            if (capturing) capture(mc);
            return;
        }
        if (s.state.players.size() < 2 && t < 0) return;
        t++;
        if (t == 1) {
            s.state.players.get(1).tickets = 3;
            s.host.markDirty();
        }
        switch (t) {
            case 40 -> { open(mc, new LobbyScreen()); }
            case 50 -> { capturing = true; mark("lobby"); }
            case 140 -> { open(mc, new HostSettingsScreen(null)); mark("settings"); }
            case 220 -> {
                MapPack p = PackManager.getActive();
                MapEditorScreen ed = new MapEditorScreen(null, p);
                open(mc, ed);
                mark("editor");
            }
            case 235 -> { if (mc.currentScreen instanceof MapEditorScreen ed) scriptEditor(ed); }
            default -> { }
        }
        if (t >= 235 && t < 900 && mc.currentScreen instanceof MapEditorScreen) {
            runMouse(mc);
            log("CUR " + cx + " " + cy + " " + mc.getWindow().getScaleFactor());
            if (cur == null && steps.isEmpty() && t > 260) {
                mark("about");
                open(mc, new AboutScreen(null));
                t = 900;
            }
        }
        if (t == 1060) {
            mark("round");
            mc.setScreen(null);
            Settings c = s.state.settings;
            c.pickMode = Settings.PickMode.VOTE;
            c.voteSeconds = 8;
            c.gather = true;
            c.travelSeconds = 6;
            c.hideSeconds = 8;
            c.seekSeconds = 60;
            s.host.startRound();
        }
        if (t > 1060) {
            Phase ph = s.state.phase;
            if (ph == Phase.PICK_AREA && phaseTicks == 50 && !voted) {
                voted = true;
                s.request(Msg.VOTE, Map.of("zone", 3));
            }
            if (ph == Phase.GATHER && phaseTicks == 2) open(mc, new DevTour.HudScreen());
            if (ph == Phase.SEEK && phaseTicks == 100) {
                for (PlayerEntry p : s.state.players) if (!s.state.isSeeker(p.id)) s.host.toggleFound(p.id);
            }
            if (ph == Phase.LOBBY && phaseTicks == 90) {
                capturing = false;
                mark("end");
                System.setProperty("hideandseek.video", "done");
            }
        }
        if (capturing) capture(mc);
    }

    private static void open(MinecraftClient mc, Screen s) {
        mc.setScreen(s);
    }
}
