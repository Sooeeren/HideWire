package com.hideandseek.game;

import com.hideandseek.map.Geometry;
import com.hideandseek.map.Zone;
import com.hideandseek.net.Session;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** This client's side of the seek-phase stages (see SeekStages): titles, reminders, the split line, sneak glow. */
public final class StageClient {
    public static final int SNEAK_COLOR = 0xFFD54F;
    private static int lastStage;
    private static int ticks;
    private static final Map<UUID, Long> LAST_SNEAK = new HashMap<>();
    /** Sticky reminder under the compass (screenshot stages), shown until this wall-clock time. */
    public static String banner;
    public static long bannerUntil;

    private StageClient() { }

    public static void reset() {
        lastStage = 0;
        LAST_SNEAK.clear();
        bannerUntil = 0;
    }

    /** Called when a new snapshot arrived. */
    public static void onState(Session s) {
        GameState st = s.state;
        int stage = st.phase == Phase.SEEK ? st.seekStage : 0;
        if (stage > lastStage && stage > 0) announce(s, SeekStages.eventAt(st, stage));
        lastStage = stage;
        if (stage == 0) bannerUntil = 0;
    }

    private static void announce(Session s, int ev) {
        GameState st = s.state;
        PlayerEntry me = st.player(s.selfId);
        boolean hiding = me != null && me.role == Role.HIDER && !me.found;
        boolean seeker = st.isSeeker(s.selfId);
        Zone z = st.zone();
        switch (ev) {
            case SeekStages.SPLIT -> {
                String where = "";
                MinecraftClient mc = MinecraftClient.getInstance();
                if (z != null && mc.player != null) where = "You're in " + z.halfName(z.halfOf(mc.player.getX(), mc.player.getZ()));
                ClientEvents.title(Text.literal("The area is split in two!").formatted(Formatting.GOLD),
                        Text.literal(seeker ? "You can now see which half each hider is in" : where));
            }
            case SeekStages.THIRD_PERSON, SeekStages.FIRST_PERSON -> {
                String kind = ev == SeekStages.THIRD_PERSON ? "THIRD PERSON" : "FIRST PERSON";
                String how = ev == SeekStages.THIRD_PERSON ? "press F5 for third person, then F2" : "first person view, then F2";
                if (hiding) {
                    ClientEvents.title(Text.literal("SCREENSHOT TIME!").formatted(Formatting.AQUA),
                            Text.literal("Send a " + kind + " screenshot to the group"));
                    banner = "📷 Send a " + kind + " screenshot (" + how + ")";
                    bannerUntil = System.currentTimeMillis() + 90_000;
                } else {
                    ClientEvents.title(Text.literal("Screenshot time").formatted(Formatting.AQUA),
                            Text.literal("Hiders must send a " + kind + " screenshot"));
                }
            }
            case SeekStages.NO_SNEAK -> ClientEvents.title(Text.literal("NO SNEAKING!").formatted(Formatting.RED),
                    Text.literal("Sneakers glow \u2022 distances on the right"));
            default -> ClientEvents.title(Text.literal(SeekStages.name(ev)).formatted(Formatting.GOLD),
                    Text.literal(SeekStages.tagline(ev)));
        }
        ClientEvents.ui(SoundEvents.BLOCK_NOTE_BLOCK_BELL.value(), ev == SeekStages.NO_SNEAK ? 0.7f : 1.2f);
    }

    public static boolean bannerActive() {
        return bannerUntil > System.currentTimeMillis() && banner != null;
    }

    /** Per tick: remember who sneaked when, draw the split line near the player. */
    public static void tick(MinecraftClient mc, Session s) {
        ticks++;
        GameState st = s.state;
        if (mc.world == null || st.phase != Phase.SEEK || st.seekStage <= 0) {
            LAST_SNEAK.clear();
            return;
        }
        if (SeekStages.active(st, SeekStages.NO_SNEAK)) {
            long now = System.currentTimeMillis();
            for (PlayerEntity pl : mc.world.getPlayers()) {
                if (pl.isSneaking()) LAST_SNEAK.put(pl.getUuid(), now);
            }
        }
        if (mc.player != null && ticks % 5 == 0 && SeekStages.active(st, SeekStages.SPLIT)) splitParticles(mc, st, mc.player);
    }

    /** Hiders still hiding glow yellow while they sneak (and a little after) from stage 4. */
    public static boolean sneakGlow(PlayerEntity player) {
        Session s = Session.get();
        if (s == null) return false;
        GameState st = s.state;
        if (!SeekStages.active(st, SeekStages.NO_SNEAK)) return false;
        Long t = LAST_SNEAK.get(player.getUuid());
        if (t == null || System.currentTimeMillis() - t > SeekStages.SNEAK_GLOW_MS) return false;
        PlayerEntry p = st.playerFor(player.getUuid(), player.getGameProfile().getName());
        return p != null && p.role == Role.HIDER && !p.found;
    }

    /** Am I sneaking during the no-sneak stage? (for a HUD warning) */
    public static boolean selfSneakWarning(MinecraftClient mc, Session s) {
        if (mc.player == null || !SeekStages.active(s.state, SeekStages.NO_SNEAK)) return false;
        PlayerEntry me = s.state.player(s.selfId);
        return me != null && me.role == Role.HIDER && !me.found && sneakGlow(mc.player);
    }

    /** Yellow dust along the split line when the player is near it. */
    private static void splitParticles(MinecraftClient mc, GameState st, ClientPlayerEntity p) {
        Zone z = st.zone();
        if (z == null || z.points.size() < 3) return;
        List<double[]> segs = Geometry.cutSegments(z.points, z.split());
        DustParticleEffect dust = new DustParticleEffect(new Vector3f(1f, 0.85f, 0.2f), 1.4f);
        for (double[] sg : segs) {
            double dx = sg[2] - sg[0], dz = sg[3] - sg[1], len = Math.hypot(dx, dz);
            if (len < 1e-6) continue;
            dx /= len;
            dz /= len;
            double t = Math.max(0, Math.min(len, (p.getX() - sg[0]) * dx + (p.getZ() - sg[1]) * dz));
            double nx = sg[0] + dx * t, nz = sg[1] + dz * t;
            if (Math.hypot(nx - p.getX(), nz - p.getZ()) > 24) continue;
            for (int k = -10; k <= 10; k++) {
                double tt = t + k * 1.5;
                if (tt < 0 || tt > len) continue;
                double x = sg[0] + dx * tt, zz = sg[1] + dz * tt;
                for (int h = 0; h < 2; h++) {
                    mc.world.addParticle(dust, x, p.getY() + h * 1.2 + mc.world.random.nextDouble() * 0.5, zz, 0, 0, 0);
                }
            }
        }
    }
}
