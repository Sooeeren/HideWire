package com.hideandseek.game;

import com.hideandseek.map.Zone;
import com.hideandseek.net.Envelope;
import com.hideandseek.net.Msg;
import com.hideandseek.net.Session;
import com.hideandseek.ui.AreaPickerScreen;
import com.hideandseek.ui.Hud;
import com.hideandseek.ui.LobbyScreen;
import com.hideandseek.ui.WheelScreen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

/** Applies host events on this client: state snapshots, sounds, titles, screens. */
public final class ClientEvents {
    private static Phase lastPhase;
    private static long lastSpinStart;
    private static boolean lastFoundSelf;

    private ClientEvents() { }

    public static void reset() {
        lastPhase = null;
        lastSpinStart = 0;
        lastFoundSelf = false;
    }

    public static void handle(Session s, Envelope e) {
        switch (e.t) {
            case Msg.SNAPSHOT -> {
                if (!s.isHost) {
                    s.onSnapshot(Session.GSON.fromJson(e.b, GameState.class));
                    com.hideandseek.map.MapShare.onSnapshot(s);
                }
                onStateUpdated(s);
            }
            case Msg.PONG -> s.onPong(e);
            case Msg.TOAST -> Hud.toast(e.s("text"), e.i("color", 0xFFFFFFFF));
            case Msg.TAUNT -> {
                Taunts.play(e.i("s", 0), e.d("x"), e.d("y"), e.d("z"), e.s("d"));
                if (!e.bool("sonar")) {
                    Hud.toast((e.bool("forced") ? "\u266A Forced taunt: " : "\u266A ") + e.s("name") + " taunted!", 0xFFCE93D8);
                }
            }
            case Msg.FOUND -> {
                ui(SoundEvents.ENTITY_PLAYER_LEVELUP, 1.5f);
                if (s.selfId.toString().equals(e.s("id"))) {
                    if (e.bool("infected")) {
                        title(Text.literal("You're infected!").formatted(Formatting.RED), Text.literal("You're a seeker now: go find the others"));
                    } else {
                        title(Text.literal("You were found!").formatted(Formatting.GOLD), Text.literal("You're out: walk around and watch"));
                    }
                }
            }
            case Msg.REVEAL_POS -> {
                if (s.state.isSeeker(s.selfId)) {
                    Hud.setReveal(e.s("name"), e.d("x"), e.d("y"), e.d("z"));
                    ui(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), 1.2f);
                }
            }
            case Msg.HOST_LEFT -> {
                if (!s.isHost) s.onHostLeft(e);
            }
            case Msg.THROWN -> TagBall.onThrown(s, e);
            case Msg.CHAT_MSG -> PartyChat.onMessage(s, e);
            case Msg.WHEEL_DATA -> WheelArt.onData(s, e);
            case Msg.DISTANCES -> Hud.setDistances(e.body());
            case Msg.VISITED -> TaskClient.onVisited(e);
            case Msg.TRAILS -> RevealMap.onTrails(e);
            case Msg.DECOY -> PowerupClient.onDecoy(e);
            case Msg.DECOY_GONE -> PowerupClient.onDecoyGone(e.s("id"));
            case Msg.SMOKE -> PowerupClient.onSmoke(e);
            case Msg.RADAR -> PowerupClient.onRadar(e);
            case Msg.HEARTBEAT -> PowerupClient.onHeartbeat(e);
            case Msg.FOOTPRINTS -> PowerupClient.onFootprints(e);
            case Msg.SPOT -> ClientGame.onHostSpot(e.i("round", -1), e.d("x"), e.d("y"), e.d("z"));
            case Msg.TILE_INDEX -> com.hideandseek.map.MapShare.onIndex(s, e);
            case Msg.TILE_DATA -> com.hideandseek.map.MapShare.onData(s, e);
            default -> { }
        }
    }

    public static void onStateUpdated(Session s) {
        s.stateVersion++;
        GameState st = s.state;
        MinecraftClient mc = MinecraftClient.getInstance();

        if (st.spin != null && st.spin.startAt != lastSpinStart) {
            lastSpinStart = st.spin.startAt;
            open(new WheelScreen());
        }
        if (st.phase != lastPhase) {
            Phase old = lastPhase;
            lastPhase = st.phase;
            if (old != null) onPhaseEnter(s, st.phase);
        }
        PlayerEntry me = st.player(s.selfId);
        lastFoundSelf = me != null && me.found;
        StageClient.onState(s);
    }

    private static void onPhaseEnter(Session s, Phase phase) {
        GameState st = s.state;
        boolean seeker = st.isSeeker(s.selfId);
        Zone z = st.zone();
        switch (phase) {
            case PICK_AREA -> {
                if (st.settings.pickMode != Settings.PickMode.RANDOM) open(new AreaPickerScreen(null));
            }
            case GATHER -> {
                closeOurScreens();
                title(Text.literal("Go to the area").formatted(Formatting.GREEN),
                        Text.literal(z == null ? "" : z.label()));
                ui(SoundEvents.BLOCK_NOTE_BLOCK_CHIME.value(), 1f);
            }
            case HIDE -> {
                closeOurScreens();
                if (seeker) {
                    title(Text.literal(st.infection() ? "You are PATIENT ZERO" : "You are the SEEKER").formatted(Formatting.RED),
                            Text.literal("Wait while the others hide..."));
                } else {
                    title(Text.literal("HIDE!").formatted(Formatting.GREEN),
                            Text.literal(st.settings.hideSeconds + " seconds" + (z == null ? "" : " in " + z.name)));
                }
                ui(SoundEvents.BLOCK_NOTE_BLOCK_PLING.value(), 1f);
            }
            case SEEK -> {
                PlayerEntry me = st.player(s.selfId);
                if (st.settings.mode == Settings.Mode.TEAMS && me != null && me.team > 0) {
                    title(Text.literal("HUNT!").formatted(me.team == 1 ? Formatting.RED : Formatting.BLUE),
                            Text.literal("Tag the " + (me.team == 1 ? "blue" : "red") + " team, don't get tagged"));
                } else if (st.settings.mode == Settings.Mode.SARDINES && !seeker) {
                    title(Text.literal("Stay hidden...").formatted(Formatting.AQUA), Text.literal("Everyone is looking for you"));
                } else {
                    title(Text.literal(seeker ? "GO FIND THEM!" : "Ready or not...").formatted(Formatting.RED),
                            Text.translatable("hideandseek.msg.here_comes", Tr.show(st.seekerNames())));
                }
                ui(SoundEvents.ENTITY_WITHER_SPAWN, 1f);
            }
            case REVEAL -> {
                SessionScores.save(s.code, st);
                title(Text.literal("Round over").formatted(Formatting.LIGHT_PURPLE),
                        Text.literal(st.result == null ? "" : Tr.show(st.result)));
                ui(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1f);
                Hud.clearReveal();
            }
            case LOBBY -> {
                closeOurScreens();
                Hud.clearReveal();
            }
            default -> { }
        }
    }

    /** Opens a game screen unless the player is busy in another menu (chat, inventory...). */
    private static void open(Screen screen) {
        MinecraftClient mc = MinecraftClient.getInstance();
        Screen cur = mc.currentScreen;
        boolean devForce = Boolean.getBoolean("hideandseek.autoscreens"); // test hook: open even on the title screen
        if (cur == null || devForce || cur instanceof WheelScreen || cur instanceof AreaPickerScreen || cur instanceof LobbyScreen) {
            mc.setScreen(screen);
        } else {
            Hud.toast("Press " + com.hideandseek.HideAndSeekClient.KEY_MAP.getBoundKeyLocalizedText().getString()
                    + " to open the game screen", 0xFFFFFFFF);
        }
    }

    private static void closeOurScreens() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.currentScreen instanceof WheelScreen || mc.currentScreen instanceof AreaPickerScreen) mc.setScreen(null);
    }

    public static void title(Text title, Text subtitle) {
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.inGameHud.setTitleTicks(5, 50, 15);
        mc.inGameHud.setSubtitle(subtitle);
        mc.inGameHud.setTitle(title);
    }

    public static void ui(SoundEvent sound, float pitch) {
        MinecraftClient.getInstance().getSoundManager().play(PositionedSoundInstance.master(sound, pitch));
    }
}
