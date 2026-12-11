package com.hideandseek.map;

import com.hideandseek.ui.Hud;
import net.minecraft.block.BlockState;
import net.minecraft.block.MapColor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.Heightmap;

import java.util.HashMap;
import java.util.Map;

/** Builds the top-down map of the active pack from chunks the player has loaded, like a minimap. */
public final class TileRecorder {
    private static boolean active;
    private static final Map<Long, Long> lastScan = new HashMap<>();
    private static long lastSave;

    private TileRecorder() { }

    public static boolean isActive() {
        return active;
    }

    public static void setActive(boolean on) {
        active = on;
        if (!on) PackManager.saveTiles();
        lastScan.clear();
    }

    public static void toggle() {
        MapPack p = PackManager.getActive();
        if (!active && p == null) {
            Hud.toast("Select or create a map pack first.", 0xFFFF5555);
            return;
        }
        setActive(!active);
        Hud.toast(active ? "Map recording ON: walk or fly around the play area." : "Map recording OFF (saved).", 0xFFFFFFFF);
    }

    public static boolean dimensionMatches(MinecraftClient mc, MapPack pack) {
        return mc.world != null && mc.world.getRegistryKey().getValue().toString().equals(pack.dimension);
    }

    public static void tick(MinecraftClient mc) {
        if (!active || mc.world == null || mc.player == null) return;
        MapPack pack = PackManager.getActive();
        if (pack == null) {
            active = false;
            return;
        }
        if (!dimensionMatches(mc, pack)) return;
        TileStore store = PackManager.tiles(pack.name);
        if (store == null) return;

        ClientWorld w = mc.world;
        int pcx = mc.player.getChunkPos().x, pcz = mc.player.getChunkPos().z;
        int radius = Math.min(mc.options.getViewDistance().getValue(), 12);
        long now = System.currentTimeMillis();
        int budget = 4;
        outer:
        for (int r = 0; r <= radius; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    int cx = pcx + dx, cz = pcz + dz;
                    long k = TileStore.key(cx, cz);
                    Long last = lastScan.get(k);
                    if (last != null && now - last < 15000) continue;
                    if (!w.getChunkManager().isChunkLoaded(cx, cz)) continue;
                    scanChunk(w, store, cx, cz);
                    lastScan.put(k, now);
                    if (--budget <= 0) break outer;
                }
            }
        }
        if (now - lastSave > 30000) {
            lastSave = now;
            store.save();
        }
    }

    private static int surface(ClientWorld w, int x, int z) {
        return w.getTopY(Heightmap.Type.WORLD_SURFACE, x, z) - 1;
    }

    private static void scanChunk(ClientWorld w, TileStore store, int cx, int cz) {
        BlockPos.Mutable pos = new BlockPos.Mutable();
        int bottom = w.getBottomY();
        boolean northLoaded = w.getChunkManager().isChunkLoaded(cx, cz - 1);
        for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
                int x = (cx << 4) + lx, z = (cz << 4) + lz;
                int h = surface(w, x, z);
                if (h < bottom) continue;
                int y = h;
                BlockState state;
                MapColor color;
                do {
                    pos.set(x, y, z);
                    state = w.getBlockState(pos);
                    color = state.getMapColor(w, pos);
                    y--;
                } while (color == MapColor.CLEAR && y > h - 16 && y > bottom);
                if (color == MapColor.CLEAR) continue;

                MapColor.Brightness b;
                if (!state.getFluidState().isEmpty()) {
                    int depth = 0;
                    BlockPos.Mutable p2 = new BlockPos.Mutable(x, pos.getY() - 1, z);
                    while (depth < 10 && p2.getY() > bottom && !w.getBlockState(p2).getFluidState().isEmpty()) {
                        depth++;
                        p2.move(0, -1, 0);
                    }
                    b = depth < 2 ? MapColor.Brightness.HIGH : depth < 5 ? MapColor.Brightness.NORMAL : MapColor.Brightness.LOW;
                } else if (lz == 0 && !northLoaded) {
                    b = MapColor.Brightness.NORMAL;
                } else {
                    int hn = surface(w, x, z - 1);
                    b = h > hn ? MapColor.Brightness.HIGH : h < hn ? MapColor.Brightness.LOW : MapColor.Brightness.NORMAL;
                }
                store.setPixel(x, z, color.getRenderColor(b));
            }
        }
    }
}
