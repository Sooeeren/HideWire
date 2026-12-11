package com.hideandseek.map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.hideandseek.HideAndSeekClient;
import com.hideandseek.HnsConfig;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

/** Loads and saves map packs in config/hideandseek/maps/<pack>/. */
public final class PackManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static MapPack active;
    private static String tilesFor;
    private static TileStore tiles;

    private PackManager() { }

    public static Path root() {
        return HnsConfig.dir().resolve("maps");
    }

    public static String folderName(String name) {
        String s = name.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "_");
        return s.isEmpty() ? "pack" : s;
    }

    public static Path dirOf(String name) {
        return root().resolve(folderName(name));
    }

    /** Display names of all packs on disk, sorted. */
    public static List<String> list() {
        List<String> out = new ArrayList<>();
        try {
            Files.createDirectories(root());
            try (Stream<Path> s = Files.list(root())) {
                s.filter(Files::isDirectory).forEach(d -> {
                    MapPack p = read(d.resolve("pack.json"));
                    if (p != null) out.add(p.name);
                });
            }
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not list map packs", e);
        }
        out.sort(String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    private static MapPack read(Path f) {
        try {
            if (!Files.exists(f)) return null;
            MapPack p = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), MapPack.class);
            if (p != null && p.zones == null) p.zones = new ArrayList<>();
            return p;
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Bad pack file {}", f, e);
            return null;
        }
    }

    public static MapPack load(String name) {
        return read(dirOf(name).resolve("pack.json"));
    }

    public static void save(MapPack pack) {
        try {
            Path d = dirOf(pack.name);
            Files.createDirectories(d);
            Files.writeString(d.resolve("pack.json"), GSON.toJson(pack), StandardCharsets.UTF_8);
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not save pack", e);
        }
    }

    public static MapPack create(String name, String server, String dimension) {
        MapPack p = new MapPack();
        p.name = name.trim();
        p.server = server == null ? "" : server;
        p.dimension = dimension;
        save(p);
        return p;
    }

    public static MapPack getActive() {
        String want = HnsConfig.get().activePack;
        if (want == null || want.isEmpty()) return null;
        if (active == null || !active.name.equals(want)) active = load(want);
        return active;
    }

    public static void setActive(String name) {
        HnsConfig.get().activePack = name == null ? "" : name;
        HnsConfig.save();
        active = null;
    }

    /** Tiles of a pack (one store kept open at a time). */
    public static TileStore tiles(String packName) {
        if (packName == null) return null;
        String folder = folderName(packName);
        if (tiles != null && folder.equals(tilesFor)) return tiles;
        if (!Files.isDirectory(dirOf(packName))) return null;
        if (tiles != null) {
            tiles.save();
            tiles.close();
        }
        tiles = new TileStore(dirOf(packName).resolve("tiles"));
        tilesFor = folder;
        return tiles;
    }

    /** Forget the cached active pack so it is re-read from disk. */
    public static void invalidateActive() {
        active = null;
    }

    /** The open tile store for this pack, only if it is already open (does not open one). */
    public static TileStore openTiles(String packName) {
        if (packName == null || tiles == null) return null;
        return folderName(packName).equals(tilesFor) ? tiles : null;
    }

    public static void saveTiles() {
        if (tiles != null) tiles.save();
    }
}
