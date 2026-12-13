package com.hideandseek.game;

import com.hideandseek.net.Session;
import net.minecraft.block.Block;
import net.minecraft.block.BlockRenderType;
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
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Prop hunt: a hider can look like a block or a mob. Only clients with the mod draw it that way; the real
 * player (and its hitbox) is unchanged, so punches and tag balls still work.
 * Ids are "block:barrel" or "mob:pig" (other namespaces as "block:mod:thing").
 */
public final class Props {
    /** The short list, used unless the host turned on "Disguise as anything". */
    public static final List<String> BLOCKS = List.of("hay_block", "barrel", "crafting_table", "oak_leaves", "cobblestone",
            "bookshelf", "pumpkin", "melon", "composter", "oak_log", "grass_block", "sand", "bricks", "tnt");
    public static final List<String> MOBS = List.of("pig", "cow", "sheep", "chicken", "villager", "armor_stand", "fox", "wolf");
    private static final Map<String, Entity> FAKES = new HashMap<>();
    private static final Map<String, Boolean> MOB_OK = new HashMap<>();
    private static List<String> allBlocks, allMobs;

    private Props() { }

    public static boolean allowed(String id) {
        return allowed(id, false);
    }

    /** Host check: is this a disguise players may pick? With "anything", every visible block and mob. */
    public static boolean allowed(String id, boolean any) {
        if (id == null) return true;
        if (id.length() > 80) return false;
        if (id.startsWith("block:")) return any ? visibleBlock(id.substring(6)) : BLOCKS.contains(id.substring(6));
        if (id.startsWith("mob:")) return any ? visibleMob(id.substring(4)) : MOBS.contains(id.substring(4));
        return false;
    }

    /** A block that actually draws something (no air, barrier, light, water...), so nobody can turn invisible. */
    private static boolean visibleBlock(String key) {
        Identifier rid = Identifier.tryParse(key);
        if (rid == null || !Registries.BLOCK.containsId(rid)) return false;
        BlockRenderType t = Registries.BLOCK.get(rid).getDefaultState().getRenderType();
        return t == BlockRenderType.MODEL || t == BlockRenderType.ENTITYBLOCK_ANIMATED;
    }

    /** A mob that can be drawn on its own: any living thing except players (armor stands count). */
    private static boolean visibleMob(String key) {
        return MOB_OK.computeIfAbsent(key, k -> {
            Identifier rid = Identifier.tryParse(k);
            if (rid == null || !Registries.ENTITY_TYPE.containsId(rid)) return false;
            EntityType<?> type = Registries.ENTITY_TYPE.get(rid);
            if (type == EntityType.PLAYER) return false;
            MinecraftClient mc = MinecraftClient.getInstance();
            if (mc.world == null) return false;
            try {
                return type.create(mc.world) instanceof LivingEntity;
            } catch (RuntimeException e) {
                return false;
            }
        });
    }

    private static String key(Identifier id) {
        return "minecraft".equals(id.getNamespace()) ? id.getPath() : id.toString();
    }

    /** Every pickable block, as "block:..." ids, sorted by name. */
    public static List<String> allBlocks() {
        if (allBlocks == null) {
            List<String> l = new ArrayList<>();
            for (Identifier id : Registries.BLOCK.getIds()) if (visibleBlock(key(id))) l.add("block:" + key(id));
            l.sort(String::compareTo);
            allBlocks = l;
        }
        return allBlocks;
    }

    /** Every pickable mob, as "mob:..." ids, sorted by name. Needs a world. */
    public static List<String> allMobs() {
        if (allMobs == null && MinecraftClient.getInstance().world != null) {
            List<String> l = new ArrayList<>();
            for (Identifier id : Registries.ENTITY_TYPE.getIds()) if (visibleMob(key(id))) l.add("mob:" + key(id));
            l.sort(String::compareTo);
            allMobs = l;
        }
        return allMobs == null ? List.of() : allMobs;
    }

    /** The name players see, in their language (e.g. "Ender Dragon"). */
    public static String label(String id) {
        if (id == null) return "Yourself";
        try {
            Identifier rid = Identifier.tryParse(id.substring(id.indexOf(':') + 1));
            if (id.startsWith("block:") && rid != null && Registries.BLOCK.containsId(rid)) return Registries.BLOCK.get(rid).getName().getString();
            if (id.startsWith("mob:") && rid != null && Registries.ENTITY_TYPE.containsId(rid)) return Registries.ENTITY_TYPE.get(rid).getName().getString();
        } catch (RuntimeException ignored) {
        }
        String s = id.substring(id.lastIndexOf(':') + 1).replace('_', ' ');
        return s.isEmpty() ? id : Character.toUpperCase(s.charAt(0)) + s.substring(1);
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

    /** Big disguises (an ender dragon on a player hitbox) must not vanish when the small hitbox leaves the screen. */
    public static boolean alwaysRender(Entity entity) {
        String d = disguiseOf(entity);
        return d != null && d.startsWith("mob:");
    }

    /** The disguise's own noise, for the "Prop sound" taunt: a mob's ambient sound or a block's placing sound. */
    public static SoundEvent soundOf(String id) {
        if (id == null) return null;
        Identifier rid = Identifier.tryParse(id.substring(id.indexOf(':') + 1));
        if (rid == null) return null;
        try {
            if (id.startsWith("block:") && Registries.BLOCK.containsId(rid)) {
                Block b = Registries.BLOCK.get(rid);
                return b.getDefaultState().getSoundGroup().getPlaceSound();
            }
            if (id.startsWith("mob:")) {
                // most mobs name their idle sound "entity.<mob>.ambient"
                Identifier snd = Identifier.tryParse(rid.getNamespace() + ":entity." + rid.getPath() + ".ambient");
                if (snd != null && Registries.SOUND_EVENT.containsId(snd)) return Registries.SOUND_EVENT.get(snd);
                Identifier hurt = Identifier.tryParse(rid.getNamespace() + ":entity." + rid.getPath() + ".hurt");
                if (hurt != null && Registries.SOUND_EVENT.containsId(hurt)) return Registries.SOUND_EVENT.get(hurt);
            }
        } catch (RuntimeException ignored) {
        }
        return null;
    }

    /** Called instead of drawing a player. Returns true if it drew the disguise. */
    public static boolean renderInstead(Entity entity, double x, double y, double z, float yaw, float tickDelta,
                                        MatrixStack m, VertexConsumerProvider consumers, int light) {
        String d = disguiseOf(entity);
        if (d == null) return false;
        MinecraftClient mc = MinecraftClient.getInstance();
        try {
            if (d.startsWith("block:")) {
                Identifier rid = Identifier.tryParse(d.substring(6));
                if (rid == null || !Registries.BLOCK.containsId(rid)) return false;
                BlockState state = Registries.BLOCK.get(rid).getDefaultState();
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
                Identifier rid = Identifier.tryParse(k.substring(4));
                if (rid == null || !Registries.ENTITY_TYPE.containsId(rid) || mc.world == null) return null;
                return Registries.ENTITY_TYPE.get(rid).create(mc.world);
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
