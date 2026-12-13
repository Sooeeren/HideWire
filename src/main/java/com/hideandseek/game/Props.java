package com.hideandseek.game;

import com.hideandseek.net.Session;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Prop hunt: a hider can look like a block or an animal. Only clients with the mod draw it that way; the real
 * player (and its hitbox) is unchanged, so punches and tag balls still work.
 */
public final class Props {
    public static final List<String> BLOCKS = List.of("hay_block", "barrel", "crafting_table", "oak_leaves", "cobblestone",
            "bookshelf", "pumpkin", "melon", "composter", "oak_log", "grass_block", "sand", "bricks", "tnt");
    public static final List<String> MOBS = List.of("pig", "cow", "sheep", "chicken", "villager", "armor_stand", "fox", "wolf");
    private static final Map<String, Entity> FAKES = new HashMap<>();

    private Props() { }

    public static boolean allowed(String id) {
        if (id == null) return true;
        if (id.startsWith("block:")) return BLOCKS.contains(id.substring(6));
        if (id.startsWith("mob:")) return MOBS.contains(id.substring(4));
        return false;
    }

    public static String label(String id) {
        if (id == null) return "Yourself";
        String s = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    public static void reset() {
        FAKES.clear();
    }

    /** Is this player shown as a prop right now? Returns its disguise, or null. */
    public static String disguiseOf(Entity entity) {
        if (!(entity instanceof PlayerEntity pl)) return null;
        Session s = Session.get();
        if (s == null) return null;
        GameState st = s.state;
        if (!st.settings.props || (st.phase != Phase.HIDE && st.phase != Phase.SEEK)) return null;
        String name = pl.getGameProfile().getName();
        PlayerEntry p = entity instanceof DecoyEntity d ? st.player(d.owner) : st.playerFor(pl.getUuid(), name);
        if (p == null || p.role != Role.HIDER || p.found || p.disguise == null) return null;
        return p.disguise;
    }

    /** Called instead of drawing a player. Returns true if it drew the disguise. */
    public static boolean renderInstead(Entity entity, double x, double y, double z, float yaw, float tickDelta,
                                        MatrixStack m, VertexConsumerProvider consumers, int light) {
        String d = disguiseOf(entity);
        if (d == null) return false;
        MinecraftClient mc = MinecraftClient.getInstance();
        try {
            if (d.startsWith("block:")) {
                BlockState state = Registries.BLOCK.get(Identifier.tryParse("minecraft:" + d.substring(6))).getDefaultState();
                m.push();
                m.translate(x, y, z);
                // blocks snap to the four directions so they look placed, not spinning
                float snap = Math.round(((PlayerEntity) entity).getYaw() / 90f) * 90f;
                m.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-snap));
                m.translate(-0.5, 0, -0.5);
                mc.getBlockRenderManager().renderBlockAsEntity(state, m, consumers, light, OverlayTexture.DEFAULT_UV);
                m.pop();
                return true;
            }
            Entity fake = FAKES.computeIfAbsent(d, k -> {
                EntityType<?> type = Registries.ENTITY_TYPE.get(Identifier.tryParse("minecraft:" + k.substring(4)));
                return mc.world == null ? null : type.create(mc.world);
            });
            if (fake == null) return false;
            float bodyYaw = entity instanceof LivingEntity le ? le.bodyYaw : entity.getYaw();
            fake.setPosition(entity.getX(), entity.getY(), entity.getZ());
            fake.prevX = entity.prevX;
            fake.prevY = entity.prevY;
            fake.prevZ = entity.prevZ;
            fake.setYaw(entity.getYaw());
            fake.prevYaw = entity.prevYaw;
            fake.setPitch(entity.getPitch());
            fake.setOnGround(entity.isOnGround());
            if (fake instanceof LivingEntity f && entity instanceof LivingEntity le) {
                f.bodyYaw = bodyYaw;
                f.prevBodyYaw = le.prevBodyYaw;
                f.headYaw = le.headYaw;
                f.prevHeadYaw = le.prevHeadYaw;
            }
            fake.age = entity.age;
            mc.getEntityRenderDispatcher().render(fake, x, y, z, yaw, tickDelta, m, consumers, light);
            return true;
        } catch (RuntimeException ex) {
            return false; // an odd block or mob: just draw the player
        }
    }
}
