package com.hideandseek;

import com.hideandseek.game.ClientGame;
import com.hideandseek.game.GameState;
import com.hideandseek.game.PlayerEntry;
import com.hideandseek.game.Phase;
import com.hideandseek.game.Role;
import com.hideandseek.game.TagBall;
import com.hideandseek.map.PackManager;
import com.hideandseek.map.TileRecorder;
import com.hideandseek.net.Msg;
import com.hideandseek.net.Session;
import com.hideandseek.ui.AreaPickerScreen;
import com.hideandseek.ui.Hud;
import com.hideandseek.ui.LobbyScreen;
import com.hideandseek.ui.TauntScreen;
import com.hideandseek.game.PartyChat;
import com.hideandseek.ui.PartyChatScreen;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

public final class HideAndSeekClient implements ClientModInitializer {
    public static final String MOD_ID = "hideandseek";
    public static final Logger LOG = LoggerFactory.getLogger(MOD_ID);
    /** Mod version without the Minecraft part ("1.9.0", not "1.9.0+mc1.20.1"): rooms work across Minecraft versions. */
    public static final String VERSION = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(MOD_ID)
            .map(c -> c.getMetadata().getVersion().getFriendlyString().split("\\+")[0]).orElse("?");

    public static KeyBinding KEY_MENU;
    public static KeyBinding KEY_TAUNT;
    public static KeyBinding KEY_MAP;
    public static KeyBinding KEY_THROW;
    public static KeyBinding KEY_CHAT;
    public static KeyBinding KEY_POWERUP;
    public static KeyBinding KEY_DISGUISE;
    public static KeyBinding KEY_TASKS;

    @Override
    public void onInitializeClient() {
        HnsConfig.load();

        KEY_MENU = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.hideandseek.menu",
                InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_H, "category.hideandseek"));
        KEY_TAUNT = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.hideandseek.taunt",
                InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_G, "category.hideandseek"));
        KEY_MAP = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.hideandseek.map",
                InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_M, "category.hideandseek"));

        KEY_THROW = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.hideandseek.throw",
                InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_R, "category.hideandseek"));
        KEY_CHAT = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.hideandseek.chat",
                InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_Y, "category.hideandseek"));
        KEY_POWERUP = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.hideandseek.powerup",
                InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_V, "category.hideandseek"));
        KEY_DISGUISE = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.hideandseek.disguise",
                InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_P, "category.hideandseek"));
        KEY_TASKS = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.hideandseek.tasks",
                InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_J, "category.hideandseek"));

        // Party chat: /hc <message> goes to the room only (client command, never sent to the server).
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> {
            for (String name : new String[]{"hc", "hnschat"}) {
                dispatcher.register(ClientCommandManager.literal(name)
                        .then(ClientCommandManager.argument("message", StringArgumentType.greedyString())
                                .executes(ctx -> PartyChat.send(StringArgumentType.getString(ctx, "message")) ? 1 : 0)));
            }
        });

        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        com.hideandseek.compat.Compat.registerHud(Hud::render);
        com.hideandseek.compat.Compat.registerWorldRender(TagBall::render);
        com.hideandseek.compat.Compat.registerWorldRender(com.hideandseek.game.ZoneWall::render);
        com.hideandseek.compat.Compat.registerWorldRender(com.hideandseek.game.TaskClient::render);

        // Found detection: the seeker hitting a hider tags them.
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (!world.isClient || !(entity instanceof PlayerEntity target)) return ActionResult.PASS;
            Session s = Session.get();
            if (s == null) return ActionResult.PASS;
            if (entity instanceof com.hideandseek.game.DecoyEntity d) { // client-only: never tell the server
                if (s.state.phase == Phase.SEEK && s.state.hunts(s.state.player(s.selfId))) {
                    s.request(Msg.FOUND_CLAIM, Map.of("via", "decoy", "decoy", d.decoyId));
                }
                return ActionResult.FAIL;
            }
            GameState st = s.state;
            if (st.phase != Phase.SEEK || !st.hunts(st.player(s.selfId))) return ActionResult.PASS;
            PlayerEntry pe = st.player(target.getUuid());
            if (pe == null) pe = st.playerByName(target.getGameProfile().getName());
            if (st.canTag(st.player(s.selfId), pe)) {
                s.request(Msg.FOUND_CLAIM, Map.of("id", pe.id.toString(), "name", pe.name, "via", "melee"));
            }
            return ActionResult.PASS;
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            TileRecorder.setActive(false);
            ClientGame.reset();
            TagBall.reset();
            com.hideandseek.game.PowerupClient.reset();
            com.hideandseek.game.Props.reset();
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            Session.leaveCurrent();
            PackManager.saveTiles();
        });
    }

    // Dev/test hooks, inert unless the system properties are set:
    // -Dhideandseek.autohost=CODE  -Dhideandseek.autojoin=CODE  -Dhideandseek.autoleave=SECONDS
    private int devTicks;
    private boolean devStarted, devLeft, devChatted;
    private int devSeekMapTicks;

    private void devHooks() {
        devTicks++;
        if (!devStarted && devTicks > 60) {
            devStarted = true;
            String host = System.getProperty("hideandseek.autohost"), join = System.getProperty("hideandseek.autojoin");
            if (host != null) Session.startHost(host);
            else if (join != null) Session.join(join);
        }
        // -Dhideandseek.autostart=infection|normal : host starts a fast round once 2+ players are in
        Session s = Session.get();
        String start = System.getProperty("hideandseek.autostart");
        if (start != null && s != null && s.isHost && s.state.phase == Phase.LOBBY && s.state.round == 0
                && s.state.players.size() >= 2 && devTicks % 20 == 0) {
            var c = s.state.settings;
            // -Dhideandseek.preset=Party : start from a built-in preset (powerups come every 15 s)
            String preset = System.getProperty("hideandseek.preset"); // "Prop_hunt" = "Prop hunt"
            if (preset != null) preset = preset.replace('_', ' ');
            if (preset != null) {
                com.hideandseek.ui.Presets.apply(c, com.hideandseek.ui.Presets.builtIn(preset));
                c.powerupEvery = 15;
                c.readyCheck = false;
            }
            c.mode = "infection".equals(start) ? com.hideandseek.game.Settings.Mode.INFECTION : com.hideandseek.game.Settings.Mode.NORMAL;
            c.pickMode = com.hideandseek.game.Settings.PickMode.RANDOM;
            c.gather = false;
            c.hideSeconds = 5;
            c.seekSeconds = Integer.getInteger("hideandseek.seekSeconds", 60);
            s.host.startRound();
        }
        // -Dhideandseek.autotag=true : when this client is a seeker in the seek phase, tag every hider
        if (Boolean.getBoolean("hideandseek.autotag") && s != null && s.state.phase == Phase.SEEK
                && s.state.isSeeker(s.selfId) && devTicks % 40 == 0) {
            for (PlayerEntry p : s.state.players) {
                if (p.role == Role.HIDER && !p.found) {
                    LOG.info("Dev hook: tagging {}", p.name);
                    s.request(Msg.FOUND_CLAIM, Map.of("id", p.id.toString(), "name", p.name));
                }
            }
        }
        // -Dhideandseek.testplay=true : screenshots of the blindfold (with chat), the seek HUD, and the tag ball;
        // as seeker it aims at the nearest player and throws tag balls
        if (Boolean.getBoolean("hideandseek.testplay") && s != null) devTestPlay(s);
        // -Dhideandseek.autoscreens=true : force game screens open and save screenshots of the wheel and the map
        if (Boolean.getBoolean("hideandseek.autoscreens") && s != null) devScreens(s);
        // -Dhideandseek.shotlobby=true : open the lobby 15s after joining and save a screenshot
        if (Boolean.getBoolean("hideandseek.shotlobby") && s != null && s.hasSnapshot()) {
            if (devLobbyTicks == 300) MinecraftClient.getInstance().setScreen(new LobbyScreen());
            if (devLobbyTicks == 360) devShot(MinecraftClient.getInstance(), "hns-lobby");
            devLobbyTicks++;
        }
        // -Dhideandseek.shotseekmap=true : as a hider in the seek phase, open the map and save a screenshot (seeker markers)
        if (Boolean.getBoolean("hideandseek.shotseekmap") && s != null && s.state.phase == Phase.SEEK && !s.state.isSeeker(s.selfId)) {
            devSeekMapTicks++;
            MinecraftClient mc = MinecraftClient.getInstance();
            if (devSeekMapTicks == 60) mc.setScreen(new AreaPickerScreen(null));
            if (devSeekMapTicks == 100) devShot(mc, "hns-seekmap");
            if (devSeekMapTicks == 105) mc.setScreen(null);
        }
        // -Dhideandseek.autopowerup=true : as a hider in the seek phase, use every powerup as soon as we get it
        if (Boolean.getBoolean("hideandseek.autopowerup") && s != null && s.state.phase == Phase.SEEK && devTicks % 40 == 0) {
            PlayerEntry me = s.state.player(s.selfId);
            if (me != null && me.role == Role.HIDER && !me.items.isEmpty()) {
                LOG.info("Dev hook: using powerup {}", me.items.get(0));
                MinecraftClient.getInstance().player.setPitch(55); // aim at the ground nearby (decoy, ventriloquist)
                com.hideandseek.ui.PowerupScreen.use(0);
            }
        }
        // -Dhideandseek.autodisguise=block:barrel (or mob:pig) : as a hider in the seek phase, disguise once
        String disguise = System.getProperty("hideandseek.autodisguise");
        if (disguise != null && !devDisguised && s != null && s.state.phase == Phase.SEEK && !s.state.isSeeker(s.selfId)) {
            devDisguised = true;
            LOG.info("Dev hook: disguising as {}", disguise);
            s.request(Msg.DISGUISE, Map.of("id", disguise));
        }
        // -Dhideandseek.shotprops=true : as a seeker in the seek phase, stand next to the nearest player and screenshot them
        if (Boolean.getBoolean("hideandseek.shotprops") && s != null && s.state.phase == Phase.SEEK && s.state.isSeeker(s.selfId)) {
            devPropTicks++;
            MinecraftClient mc = MinecraftClient.getInstance();
            if (devPropTicks % 300 == 200 && mc.player != null) {
                // by name, so it works even when the hider is too far away to be loaded
                for (PlayerEntry p : s.state.players) {
                    if (p.role != Role.HIDER || p.found) continue;
                    LOG.info("Dev hook: walking up to {}", p.name);
                    mc.player.networkHandler.sendChatCommand("execute at " + p.name + " run tp @s ~4 ~ ~4");
                    break;
                }
            }
            if (devPropTicks % 300 == 240 && mc.player != null) {
                net.minecraft.entity.player.PlayerEntity t = null;
                for (var pl : mc.world.getPlayers()) if (pl != mc.player && (t == null || mc.player.distanceTo(pl) < mc.player.distanceTo(t))) t = pl;
                if (t != null) {
                    mc.player.setYaw((float) Math.toDegrees(Math.atan2(-(t.getX() - mc.player.getX()), t.getZ() - mc.player.getZ())));
                    mc.player.setPitch(20);
                }
            }
            if (devPropTicks % 300 == 250) devShot(mc, "hns-props-" + devPropTicks / 300);
        }
        // -Dhideandseek.shotui=true : screenshots of the disguise picker and taunt wheel (hider), a prop-sound taunt,
        // and Auto layout in the map editor (seeker)
        if (Boolean.getBoolean("hideandseek.shotui") && s != null && s.state.phase == Phase.SEEK) {
            devUiTicks++;
            MinecraftClient mc = MinecraftClient.getInstance();
            if (!s.state.isSeeker(s.selfId)) {
                if (devUiTicks == 100) mc.setScreen(new com.hideandseek.ui.DisguiseScreen());
                if (devUiTicks == 130) devShot(mc, "hns-ui-disguise");
                if (devUiTicks == 135) mc.setScreen(new com.hideandseek.ui.TauntScreen());
                if (devUiTicks == 165) devShot(mc, "hns-ui-taunt");
                if (devUiTicks == 170) {
                    mc.setScreen(null);
                    LOG.info("Dev hook: prop sound taunt");
                    s.request(Msg.TAUNT_REQ, Map.of("s", com.hideandseek.game.Taunts.PROP));
                }
            } else if (com.hideandseek.map.PackManager.getActive() != null) {
                if (devUiTicks == 400) {
                    var ed = new com.hideandseek.ui.MapEditorScreen(null, com.hideandseek.map.PackManager.getActive());
                    mc.setScreen(ed);
                    ed.autoLayout();
                }
                if (devUiTicks == 440) devShot(mc, "hns-ui-autolayout");
                if (devUiTicks == 445) mc.setScreen(null);
            }
        }
        // -Dhideandseek.autochat=TEXT : send TEXT to the party chat once we're in the room
        String chat = System.getProperty("hideandseek.autochat");
        if (chat != null && !devChatted && s != null && s.hasSnapshot() && devTicks > 300) {
            devChatted = true;
            PartyChat.send(chat);
        }
        String leave = System.getProperty("hideandseek.autoleave");
        if (leave != null && !devLeft && devTicks > 60 + Integer.parseInt(leave) * 20 && Session.get() != null) {
            devLeft = true;
            LOG.info("Dev hook: leaving room");
            Session.leaveCurrent();
        }
    }

    private boolean devDisguised;
    private int devPropTicks, devUiTicks;
    private Phase devPhase;
    private int devPhaseTicks;

    private void devTestPlay(Session s) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.world == null) return;
        Phase ph = s.state.phase;
        if (ph != devPhase) {
            devPhase = ph;
            devPhaseTicks = 0;
        }
        devPhaseTicks++;
        boolean seeker = s.state.isSeeker(s.selfId);
        if (ph == Phase.HIDE && seeker) {
            if (devPhaseTicks == 10) {
                for (int i = 0; i < 8; i++) mc.inGameHud.getChatHud().addMessage(net.minecraft.text.Text.literal("Test chat line " + i + " — can you see the world behind me?"));
            }
            if (devPhaseTicks == 40) devShot(mc, "hns-blind");
        }
        if (ph == Phase.SEEK) {
            if (!seeker && devPhaseTicks == 12 && s.state.zone() != null) { // step back 10 blocks from the edge
                double[] e = com.hideandseek.map.Geometry.nearestOnEdge(s.state.zone().points, mc.player.getX(), mc.player.getZ());
                double[] c = s.state.zone().center();
                double nx = e[0] - c[0], nz = e[1] - c[1], l = Math.max(1e-3, Math.hypot(nx, nz));
                devTp(mc, e[0] + nx / l * 10, e[1] + nz / l * 10);
            }
            if (!seeker && devPhaseTicks == 20 && s.state.zone() != null) { // face the nearest edge of the area
                double[] e = com.hideandseek.map.Geometry.nearestOnEdge(s.state.zone().points, mc.player.getX(), mc.player.getZ());
                mc.player.setYaw((float) Math.toDegrees(Math.atan2(-(e[0] - mc.player.getX()), e[1] - mc.player.getZ())));
                mc.player.setPitch(-5);
                mc.options.hudHidden = true;
            }
            if (!seeker && devPhaseTicks == 30) devShot(mc, "hns-wall");
            if (!seeker && devPhaseTicks == 32) mc.options.hudHidden = false;
            // back inside the area for clean stage screenshots (needs op on the dev server)
            if (!seeker && devPhaseTicks == 36 && s.state.zone() != null) {
                double[] e = com.hideandseek.map.Geometry.nearestOnEdge(s.state.zone().points, mc.player.getX(), mc.player.getZ());
                double[] c = s.state.zone().center();
                double nx = c[0] - e[0], nz = c[1] - e[1], l = Math.max(1e-3, Math.hypot(nx, nz));
                double in = Math.min(6, l * 0.5);
                devTp(mc, e[0] + nx / l * in, e[1] + nz / l * in);
            }
            if (devPhaseTicks == 30 && seeker) devShot(mc, "hns-seek-seeker");
            // stage screenshots (-Dhideandseek.stageSeconds makes them come quickly)
            int stage = s.state.seekStage;
            if (stage != devStage) {
                devStage = stage;
                devStageTicks = 0;
            }
            devStageTicks++;
            String who = seeker ? "seeker" : "hider";
            if (stage > 0 && devStageTicks == 50) devShot(mc, "hns-stage" + stage + "-" + who);
            if (stage == 1 && devStageTicks == 70) mc.setScreen(new AreaPickerScreen(null));
            if (stage == 1 && devStageTicks == 110) devShot(mc, "hns-stage1-map-" + who);
            if (stage == 1 && devStageTicks == 115) mc.setScreen(null);
            if (stage == 4 && !seeker) mc.options.sneakKey.setPressed(devStageTicks < 200);
            if (stage == 4 && seeker && devStageTicks == 120) mc.setScreen(new com.hideandseek.ui.HudLayoutScreen(null));
            if (stage == 4 && seeker && devStageTicks == 160) devShot(mc, "hns-layout");
            if (stage == 4 && seeker && devStageTicks == 165) mc.setScreen(null);
            if (seeker && Boolean.parseBoolean(System.getProperty("hideandseek.testthrow", "true"))
                    && devPhaseTicks >= 60 && devPhaseTicks % 50 == 10) {
                net.minecraft.entity.player.PlayerEntity target = null;
                for (var pl : mc.world.getPlayers()) {
                    if (pl == mc.player) continue;
                    if (target == null || mc.player.distanceTo(pl) < mc.player.distanceTo(target)) target = pl;
                }
                if (target != null) {
                    double dx = target.getX() - mc.player.getX(), dz = target.getZ() - mc.player.getZ();
                    double dy = target.getY() + target.getHeight() * 0.6 - mc.player.getEyeY();
                    double h = Math.hypot(dx, dz);
                    mc.player.setYaw((float) Math.toDegrees(Math.atan2(-dx, dz)));
                    // aim a little high to make up for the drop
                    mc.player.setPitch((float) -Math.toDegrees(Math.atan2(dy + h * h * 0.006, h)));
                    LOG.info("Dev hook: throwing tag ball at {} ({}m)", target.getGameProfile().getName(), (int) mc.player.distanceTo(target));
                    TagBall.throwBall(mc, s);
                    devBallShotAt = devPhaseTicks + 3;
                }
            }
            if (devPhaseTicks == devBallShotAt) devShot(mc, "hns-ball");
        }
    }

    private int devBallShotAt = -1;
    private int devStage, devStageTicks;
    private long devShotSpin;
    private int devMapTicks = -1;
    private int devLobbyTicks;

    private void devScreens(Session s) {
        MinecraftClient mc = MinecraftClient.getInstance();
        var sp = s.state.spin;
        if (sp != null && mc.currentScreen instanceof com.hideandseek.ui.WheelScreen && sp.startAt != devShotSpin
                && s.hostNow() > sp.startAt + sp.durationMs * 0.6) {
            devShotSpin = sp.startAt;
            devShot(mc, "hns-wheel-" + sp.kind);
        }
        if (s.state.phase == Phase.REVEAL && devMapTicks < 0) {
            devMapTicks = 0;
            mc.setScreen(new AreaPickerScreen(null));
        }
        if (devMapTicks >= 0 && ++devMapTicks == 40) devShot(mc, "hns-map");
    }

    /** Test-only: teleport with /tp (the server rejects big client-side jumps). Needs op on the dev server. */
    private static void devTp(MinecraftClient mc, double x, double z) {
        mc.player.networkHandler.sendChatCommand(String.format(java.util.Locale.ROOT, "tp @s %.2f %.2f %.2f", x, mc.player.getY(), z));
    }

    private static void devShot(MinecraftClient mc, String name) {
        net.minecraft.client.util.ScreenshotRecorder.saveScreenshot(mc.runDirectory, name + ".png", mc.getFramebuffer(),
                msg -> LOG.info("Dev screenshot: {}", msg.getString()));
    }

    private void tick(MinecraftClient mc) {
        devHooks();
        DevTour.tick(mc);
        DevVideo.tick(mc);
        Session s = Session.get();
        if (s != null) s.tick(mc);
        else ClientGame.noSession(mc);
        TileRecorder.tick(mc);

        while (KEY_MENU.wasPressed()) mc.setScreen(new LobbyScreen());
        while (KEY_MAP.wasPressed()) mc.setScreen(new AreaPickerScreen(null));
        while (KEY_TAUNT.wasPressed()) {
            if (TauntScreen.canTaunt()) mc.setScreen(new TauntScreen());
            else Hud.toast("You can taunt as a hider during the seek phase.", 0xFF888888);
        }
        while (KEY_CHAT.wasPressed()) {
            if (s != null) mc.setScreen(new PartyChatScreen());
            else Hud.toast("Join a Hide & Seek room to use party chat.", 0xFF888888);
        }
        while (KEY_THROW.wasPressed()) {
            if (s != null) TagBall.throwBall(mc, s);
        }
        while (KEY_POWERUP.wasPressed()) {
            if (s != null) mc.setScreen(new com.hideandseek.ui.PowerupScreen());
        }
        while (KEY_DISGUISE.wasPressed()) {
            if (s != null && s.state.settings.props) mc.setScreen(new com.hideandseek.ui.DisguiseScreen());
            else if (s != null) Hud.toast("The host hasn't turned on prop hunt disguises.", 0xFF888888);
        }
        while (KEY_TASKS.wasPressed()) {
            if (s != null) mc.setScreen(new com.hideandseek.ui.TaskScreen());
        }
        TagBall.tick(mc, s);
        com.hideandseek.game.Spectate.tick(mc);
    }
}
