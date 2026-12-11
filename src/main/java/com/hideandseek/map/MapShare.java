package com.hideandseek.map;

import com.google.gson.JsonObject;
import com.hideandseek.HideAndSeekClient;
import com.hideandseek.net.Envelope;
import com.hideandseek.net.Msg;
import com.hideandseek.net.Session;
import net.minecraft.client.MinecraftClient;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.*;
import java.util.stream.Stream;
import java.util.zip.CRC32;

/**
 * Automatic map sharing. The host announces its tiles (name + checksum); clients request the ones
 * they are missing or that differ; the host streams them in 32 KB pieces over the relay.
 * Received tiles and zones are saved as a normal local map pack, so players keep the map
 * (and can host it themselves after a handover).
 */
public final class MapShare {
    private static final int CHUNK = 32 * 1024;
    private static final long REREQUEST_MS = 45000;

    private MapShare() { }

    // ------------------------------------------------------------------ shared helpers

    private static Path tilesDir(String pack) {
        return PackManager.dirOf(pack).resolve("tiles");
    }

    private static final Map<Path, long[]> CRC_CACHE = new HashMap<>(); // path -> {mtime, size, crc}

    private static long crcOf(Path f) {
        try {
            long mtime = Files.getLastModifiedTime(f).toMillis(), size = Files.size(f);
            long[] c = CRC_CACHE.get(f);
            if (c != null && c[0] == mtime && c[1] == size) return c[2];
            CRC32 crc = new CRC32();
            crc.update(Files.readAllBytes(f));
            CRC_CACHE.put(f, new long[]{mtime, size, crc.getValue()});
            return crc.getValue();
        } catch (Exception e) {
            return -1;
        }
    }

    /** tile name ("x_z") -> crc for every tile file of a pack. */
    private static Map<String, Long> localIndex(String pack) {
        Map<String, Long> out = new HashMap<>();
        Path dir = tilesDir(pack);
        if (!Files.isDirectory(dir)) return out;
        try (Stream<Path> s = Files.list(dir)) {
            s.forEach(f -> {
                String n = f.getFileName().toString();
                if (n.endsWith(".png") && n.matches("-?\\d+_-?\\d+\\.png")) out.put(n.substring(0, n.length() - 4), crcOf(f));
            });
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not index tiles of {}", pack, e);
        }
        return out;
    }

    // ------------------------------------------------------------------ host side

    /** Body of a TILE_INDEX message, or null if there is no pack. */
    public static Object buildIndex(String packName) {
        if (packName == null) return null;
        TileStore open = PackManager.openTiles(packName);
        if (open != null) open.save(); // make sure freshly recorded tiles are on disk
        MapPack pack = PackManager.load(packName);
        Map<String, Object> body = new HashMap<>();
        body.put("pack", packName);
        body.put("dim", pack != null ? pack.dimension : "minecraft:overworld");
        body.put("server", pack != null ? pack.server : "");
        body.put("tiles", localIndex(packName));
        return body;
    }

    /** Streams requested tiles, a few pieces per tick, as broadcasts (everyone who needs them takes them). */
    public static final class Sender {
        private final LinkedHashSet<String> queue = new LinkedHashSet<>();
        private String current;
        private byte[] data;
        private long crc;
        private int next, total;

        public void queue(String key) {
            if (key.matches("-?\\d+_-?\\d+") && !key.equals(current)) queue.add(key);
        }

        public void clear() {
            queue.clear();
            current = null;
            data = null;
        }

        public void tick(Session s, String pack) {
            if (pack == null) return;
            for (int sent = 0; sent < 2; sent++) {
                if (data == null) {
                    if (queue.isEmpty()) return;
                    Iterator<String> it = queue.iterator();
                    current = it.next();
                    it.remove();
                    try {
                        Path f = tilesDir(pack).resolve(current + ".png");
                        if (!Files.exists(f)) {
                            data = null;
                            continue;
                        }
                        data = Files.readAllBytes(f);
                        CRC32 c = new CRC32();
                        c.update(data);
                        crc = c.getValue();
                        next = 0;
                        total = Math.max(1, (data.length + CHUNK - 1) / CHUNK);
                    } catch (Exception e) {
                        data = null;
                        continue;
                    }
                }
                int from = next * CHUNK, to = Math.min(data.length, from + CHUNK);
                String part = Base64.getEncoder().encodeToString(Arrays.copyOfRange(data, from, to));
                s.sendRaw(Msg.TILE_DATA, Map.of("pack", pack, "k", current, "crc", crc, "i", next, "n", total, "d", part));
                if (++next >= total) {
                    data = null;
                    current = null;
                }
            }
        }
    }

    // ------------------------------------------------------------------ client side

    private static String indexPack;
    private static final Map<String, Long> wanted = new HashMap<>();     // key -> crc we need
    private static final Map<String, Long> requestedAt = new HashMap<>(); // key -> when we asked
    private static final Map<String, byte[][]> partial = new HashMap<>();
    private static int totalWanted, received;

    public static void reset() {
        indexPack = null;
        wanted.clear();
        requestedAt.clear();
        partial.clear();
        totalWanted = 0;
        received = 0;
    }

    /** Number of map images saved locally for a pack. */
    public static int localTileCount(String pack) {
        Path dir = tilesDir(pack);
        if (!Files.isDirectory(dir)) return 0;
        try (Stream<Path> s = Files.list(dir)) {
            return (int) s.filter(f -> f.getFileName().toString().endsWith(".png")).count();
        } catch (Exception e) {
            return 0;
        }
    }

    /** "Downloading map 3/12" while tiles are coming in, else null. */
    public static String progress() {
        if (wanted.isEmpty() || totalWanted == 0) return null;
        return "Downloading map " + received + "/" + totalWanted;
    }

    public static void onIndex(Session s, Envelope e) {
        if (s.isHost) return;
        String pack = e.s("pack");
        if (pack == null || pack.isBlank()) return;
        ensureLocalPack(s, pack, e.s("dim"), e.s("server"));
        JsonObject tiles = e.body().has("tiles") ? e.body().getAsJsonObject("tiles") : new JsonObject();
        Map<String, Long> have = localIndex(pack);
        if (!pack.equals(indexPack)) {
            reset();
            indexPack = pack;
        }
        // forget tiles the (possibly new) host doesn't have
        wanted.keySet().retainAll(tiles.keySet());
        requestedAt.keySet().retainAll(tiles.keySet());
        partial.keySet().retainAll(tiles.keySet());
        for (String k : tiles.keySet()) {
            long crc = tiles.get(k).getAsLong();
            Long mine = have.get(k);
            if (mine == null || mine != crc) wanted.put(k, crc);
            else wanted.remove(k);
        }
        if (wanted.isEmpty()) {
            totalWanted = 0;
            received = 0;
        } else {
            totalWanted = received + wanted.size();
        }
        requestMissing(s);
    }

    private static void requestMissing(Session s) {
        if (indexPack == null || wanted.isEmpty()) return;
        long now = System.currentTimeMillis();
        List<String> keys = new ArrayList<>();
        for (String k : wanted.keySet()) {
            Long at = requestedAt.get(k);
            if (at == null || now - at > REREQUEST_MS) {
                keys.add(k);
                requestedAt.put(k, now);
            }
            if (keys.size() >= 300) break;
        }
        if (!keys.isEmpty()) s.request(Msg.TILE_REQ, Map.of("pack", indexPack, "keys", keys));
    }

    private static long lastRetry;

    public static void tick(Session s) {
        if (s.isHost || wanted.isEmpty()) return;
        long now = System.currentTimeMillis();
        if (now - lastRetry > 5000) {
            lastRetry = now;
            requestMissing(s);
        }
    }

    public static void onData(Session s, Envelope e) {
        if (s.isHost) return;
        String pack = e.s("pack"), k = e.s("k");
        if (pack == null || k == null || !pack.equals(indexPack) || !k.matches("-?\\d+_-?\\d+")) return;
        Long want = wanted.get(k);
        long crc = e.l("crc");
        if (want == null || want != crc) return; // we don't need this one (someone else asked for it)
        int i = e.i("i", 0), n = e.i("n", 1);
        if (n <= 0 || n > 512 || i < 0 || i >= n) return;
        byte[][] parts = partial.computeIfAbsent(k, x -> new byte[n][]);
        if (parts.length != n) {
            parts = new byte[n][];
            partial.put(k, parts);
        }
        try {
            parts[i] = Base64.getDecoder().decode(e.s("d"));
        } catch (IllegalArgumentException ex) {
            return;
        }
        for (byte[] p : parts) if (p == null) return;

        int len = 0;
        for (byte[] p : parts) len += p.length;
        byte[] all = new byte[len];
        int off = 0;
        for (byte[] p : parts) {
            System.arraycopy(p, 0, all, off, p.length);
            off += p.length;
        }
        partial.remove(k);
        CRC32 c = new CRC32();
        c.update(all);
        if (c.getValue() != crc) return; // corrupted, will be re-requested
        try {
            Path dir = tilesDir(pack);
            Files.createDirectories(dir);
            Path tmp = dir.resolve(k + ".png.part"), dst = dir.resolve(k + ".png");
            Files.write(tmp, all);
            Files.move(tmp, dst, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception ex) {
            HideAndSeekClient.LOG.warn("Could not save downloaded tile {}", k, ex);
            return;
        }
        wanted.remove(k);
        requestedAt.remove(k);
        received++;
        String[] xz = k.split("_");
        TileStore open = PackManager.openTiles(pack);
        if (open != null) open.invalidate(Integer.parseInt(xz[0]), Integer.parseInt(xz[1]));
        if (wanted.isEmpty()) {
            HideAndSeekClient.LOG.info("Map {} downloaded ({} tiles)", pack, received);
            com.hideandseek.ui.Hud.toast("Map \"" + pack + "\" downloaded (" + received + " tiles).", 0xFF81C784);
            totalWanted = 0;
            received = 0;
        }
    }

    /** Make sure a local pack with this name exists; packs received from a host follow the host's zones. */
    private static void ensureLocalPack(Session s, String pack, String dim, String server) {
        MapPack local = PackManager.load(pack);
        if (local == null) {
            local = new MapPack();
            local.name = pack;
            local.dimension = dim == null ? "minecraft:overworld" : dim;
            local.server = server == null ? "" : server;
            local.fromHost = true;
        }
        if (local.fromHost && pack.equals(s.state.packName)) syncZones(local, s);
        else if (local.fromHost) PackManager.save(local);
    }

    /** Copy the host's zones into a received pack (called when snapshots arrive). */
    public static void syncZones(MapPack local, Session s) {
        local.zones = new ArrayList<>();
        int max = 0;
        for (Zone z : s.state.zones) {
            local.zones.add(Session.GSON.fromJson(Session.GSON.toJson(z), Zone.class));
            max = Math.max(max, z.id);
        }
        local.nextId = Math.max(local.nextId, max + 1);
        PackManager.save(local);
        PackManager.invalidateActive();
    }

    private static String lastZonesJson;

    /** Keep a received pack's zones in step with the host, so the map works offline and after a handover. */
    public static void onSnapshot(Session s) {
        if (s.isHost || s.state.packName == null) return;
        String json = Session.GSON.toJson(s.state.zones);
        if (json.equals(lastZonesJson)) return;
        MapPack local = PackManager.load(s.state.packName);
        if (local == null || !local.fromHost) return;
        lastZonesJson = json;
        syncZones(local, s);
    }

    static MinecraftClient mc() {
        return MinecraftClient.getInstance();
    }
}
