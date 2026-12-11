package com.hideandseek.map;

import com.hideandseek.HideAndSeekClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/** Top-down map image split into 256x256 block tiles (1 pixel = 1 block), saved as PNG files. */
public final class TileStore {
    public static final int SIZE = 256;
    private static int textureCounter;

    public static final class Tile {
        public final int tx, tz;
        NativeImage image;
        NativeImageBackedTexture texture;
        public Identifier id;
        boolean texDirty, diskDirty;

        Tile(int tx, int tz) {
            this.tx = tx;
            this.tz = tz;
        }
    }

    private final Path dir;
    private final Map<Long, Tile> loaded = new HashMap<>();
    private final Set<Long> known = new HashSet<>();
    private long lastUpload;

    public TileStore(Path dir) {
        this.dir = dir;
        try {
            Files.createDirectories(dir);
            try (Stream<Path> s = Files.list(dir)) {
                s.forEach(f -> {
                    String n = f.getFileName().toString();
                    if (!n.endsWith(".png")) return;
                    String[] parts = n.substring(0, n.length() - 4).split("_");
                    if (parts.length != 2) return;
                    try {
                        known.add(key(Integer.parseInt(parts[0]), Integer.parseInt(parts[1])));
                    } catch (NumberFormatException ignored) {
                    }
                });
            }
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not read tiles in {}", dir, e);
        }
    }

    public static long key(int tx, int tz) {
        return ((long) tx << 32) | (tz & 0xFFFFFFFFL);
    }

    public static int keyX(long k) {
        return (int) (k >> 32);
    }

    public static int keyZ(long k) {
        return (int) k;
    }

    public Set<Long> knownTiles() {
        return known;
    }

    private Path file(int tx, int tz) {
        return dir.resolve(tx + "_" + tz + ".png");
    }

    public Tile get(int tx, int tz, boolean create) {
        long k = key(tx, tz);
        Tile t = loaded.get(k);
        if (t != null) return t;
        if (!known.contains(k) && !create) return null;
        t = new Tile(tx, tz);
        Path f = file(tx, tz);
        try {
            if (Files.exists(f)) {
                try (InputStream in = Files.newInputStream(f)) {
                    t.image = NativeImage.read(in);
                }
            }
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not read tile {}", f, e);
        }
        if (t.image == null || t.image.getWidth() != SIZE || t.image.getHeight() != SIZE) {
            if (t.image != null) t.image.close();
            t.image = new NativeImage(SIZE, SIZE, true);
            t.image.fillRect(0, 0, SIZE, SIZE, 0);
        }
        t.texture = new NativeImageBackedTexture(t.image);
        t.id = com.hideandseek.compat.Compat.id("maptile/" + (textureCounter++));
        MinecraftClient.getInstance().getTextureManager().registerTexture(t.id, t.texture);
        loaded.put(k, t);
        known.add(k);
        return t;
    }

    /** @param abgr color in NativeImage (ABGR) order */
    public void setPixel(int wx, int wz, int abgr) {
        Tile t = get(Math.floorDiv(wx, SIZE), Math.floorDiv(wz, SIZE), true);
        int px = Math.floorMod(wx, SIZE), pz = Math.floorMod(wz, SIZE);
        if (t.image.getColor(px, pz) == abgr) return;
        t.image.setColor(px, pz, abgr);
        t.texDirty = true;
        t.diskDirty = true;
    }

    /** Re-uploads changed tiles to the GPU (throttled). Call from the render thread. */
    public void uploadDirty() {
        long now = System.currentTimeMillis();
        if (now - lastUpload < 400) return;
        lastUpload = now;
        for (Tile t : loaded.values()) {
            if (t.texDirty) {
                t.texDirty = false;
                t.texture.upload();
            }
        }
    }

    public void save() {
        for (Tile t : loaded.values()) {
            if (!t.diskDirty) continue;
            try {
                Files.createDirectories(dir);
                t.image.writeTo(file(t.tx, t.tz));
                t.diskDirty = false;
            } catch (Exception e) {
                HideAndSeekClient.LOG.warn("Could not save tile", e);
            }
        }
    }

    /** Drops a loaded tile so the next access re-reads it from disk (after it was downloaded). */
    public void invalidate(int tx, int tz) {
        long k = key(tx, tz);
        known.add(k);
        Tile t = loaded.remove(k);
        if (t != null) MinecraftClient.getInstance().getTextureManager().destroyTexture(t.id);
    }

    public Path dir() {
        return dir;
    }

    public void close() {
        for (Tile t : loaded.values()) {
            MinecraftClient.getInstance().getTextureManager().destroyTexture(t.id);
        }
        loaded.clear();
    }
}
