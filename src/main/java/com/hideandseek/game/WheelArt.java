package com.hideandseek.game;

import com.hideandseek.HideAndSeekClient;
import com.hideandseek.HnsConfig;
import com.hideandseek.net.Envelope;
import com.hideandseek.net.Msg;
import com.hideandseek.net.Session;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;
import java.util.zip.CRC32;

/**
 * The host's custom wheel picture. The host drops a PNG into config/hideandseek/wheel/ and picks it in the
 * settings; it is shrunk to at most 256 px, cached by CRC and sent to everyone through the relay in pieces.
 * Clients keep a cache too, so a new host (after a handover) can keep sharing it.
 */
public final class WheelArt {
    private static final int MAX = 256;
    private static final int CHUNK = 32 * 1024;

    // loaded texture
    private static long texCrc;
    private static Identifier texId;
    private static NativeImageBackedTexture texture;
    private static int texW, texH, texCounter;
    // client download
    private static long lastRequest;
    private static long partialCrc;
    private static byte[][] parts;
    // host upload
    private static byte[] sendData;
    private static long sendCrc;
    private static int sendNext, sendTotal;

    private WheelArt() { }

    public static Path dir() {
        return HnsConfig.dir().resolve("wheel");
    }

    private static Path cacheFile(long crc) {
        return dir().resolve("cache").resolve(Long.toHexString(crc) + ".png");
    }

    /** PNG files the host can pick, sorted by name. */
    public static List<String> images() {
        List<String> out = new ArrayList<>();
        try {
            Files.createDirectories(dir());
            try (Stream<Path> s = Files.list(dir())) {
                s.filter(Files::isRegularFile).map(p -> p.getFileName().toString())
                        .filter(n -> n.toLowerCase(Locale.ROOT).endsWith(".png")).sorted(String.CASE_INSENSITIVE_ORDER).forEach(out::add);
            }
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not list wheel pictures", e);
        }
        return out;
    }

    /**
     * Host: use this picture (file name in the wheel folder), or none when null.
     * Returns an error message, or null when it worked.
     */
    public static String select(Settings c, String file) {
        if (file == null || file.isBlank()) {
            c.wheelImage = null;
            c.wheelImageCrc = 0;
            remember(null, c.wheelStyle);
            return null;
        }
        Path f = dir().resolve(file);
        try (InputStream in = Files.newInputStream(f)) {
            byte[] png;
            try (NativeImage img = NativeImage.read(in)) {
                png = shrink(img);
            }
            long crc = crc(png);
            Path cache = cacheFile(crc);
            Files.createDirectories(cache.getParent());
            if (!Files.exists(cache)) Files.write(cache, png);
            c.wheelImage = file;
            c.wheelImageCrc = crc;
            remember(file, c.wheelStyle);
            return null;
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not use wheel picture {}", f, e);
            return "Couldn't read " + file + " (it must be a PNG image)";
        }
    }

    /** Host: start a new room with the picture and style from last time. */
    public static void restore(Settings c) {
        HnsConfig cfg = HnsConfig.get();
        if (cfg.wheelStyle != null) c.wheelStyle = cfg.wheelStyle;
        if (cfg.wheelImage != null && Files.exists(dir().resolve(cfg.wheelImage))) select(c, cfg.wheelImage);
    }

    public static void remember(String file, Settings.WheelStyle style) {
        HnsConfig cfg = HnsConfig.get();
        cfg.wheelImage = file;
        cfg.wheelStyle = style;
        HnsConfig.save();
    }

    /** At most MAX x MAX (keeping the shape), as PNG bytes. */
    private static byte[] shrink(NativeImage img) throws Exception {
        int w = img.getWidth(), h = img.getHeight();
        double scale = Math.min(1.0, (double) MAX / Math.max(w, h));
        if (scale >= 1.0) return img.getBytes();
        int nw = Math.max(1, (int) Math.round(w * scale)), nh = Math.max(1, (int) Math.round(h * scale));
        try (NativeImage small = new NativeImage(nw, nh, true)) {
            img.resizeSubRectTo(0, 0, w, h, small);
            return small.getBytes();
        }
    }

    private static long crc(byte[] data) {
        CRC32 c = new CRC32();
        c.update(data);
        return c.getValue();
    }

    // ------------------------------------------------------------------ every client (and the host)

    /** Per tick: load the room's picture from the cache, or ask the host for it. Host: send queued pieces. */
    public static void tick(Session s) {
        long crc = s.state.settings.wheelImageCrc;
        if (crc != 0 && crc != texCrc) {
            Path f = cacheFile(crc);
            if (Files.exists(f)) {
                try {
                    load(crc, Files.readAllBytes(f));
                } catch (Exception e) {
                    HideAndSeekClient.LOG.warn("Could not load cached wheel picture", e);
                    texCrc = crc; // don't retry every tick
                }
            } else if (!s.isHost && System.currentTimeMillis() - lastRequest > 10000) {
                lastRequest = System.currentTimeMillis();
                s.request(Msg.WHEEL_REQ, Map.of("crc", crc));
            }
        }
        if (s.isHost) sendPieces(s);
    }

    /** The picture to draw for this room, or null. */
    public static Identifier texture(Settings c) {
        return c.wheelImageCrc != 0 && c.wheelImageCrc == texCrc ? texId : null;
    }

    /** Width / height of the loaded picture. */
    public static float aspect() {
        return texH == 0 ? 1f : (float) texW / texH;
    }

    private static void load(long crc, byte[] png) throws Exception {
        NativeImage img;
        try (InputStream in = new ByteArrayInputStream(png)) {
            img = NativeImage.read(in);
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (texId != null) mc.getTextureManager().destroyTexture(texId);
        texture = new NativeImageBackedTexture(img);
        texId = com.hideandseek.compat.Compat.id("wheel/" + (texCounter++));
        mc.getTextureManager().registerTexture(texId, texture);
        texW = img.getWidth();
        texH = img.getHeight();
        texCrc = crc;
    }

    // ------------------------------------------------------------------ sharing

    /** Host: someone is missing the picture; broadcast it (everyone who needs it takes the pieces). */
    public static void onRequest(Session s, long crc) {
        if (crc == 0 || crc != s.state.settings.wheelImageCrc || crc == sendCrc && sendData != null) return;
        try {
            byte[] data = Files.readAllBytes(cacheFile(crc));
            if (crc(data) != crc) return;
            sendData = data;
            sendCrc = crc;
            sendNext = 0;
            sendTotal = Math.max(1, (data.length + CHUNK - 1) / CHUNK);
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not send the wheel picture", e);
        }
    }

    private static void sendPieces(Session s) {
        for (int sent = 0; sent < 2 && sendData != null; sent++) {
            int from = sendNext * CHUNK, to = Math.min(sendData.length, from + CHUNK);
            String part = Base64.getEncoder().encodeToString(Arrays.copyOfRange(sendData, from, to));
            s.sendRaw(Msg.WHEEL_DATA, Map.of("crc", sendCrc, "i", sendNext, "n", sendTotal, "d", part));
            if (++sendNext >= sendTotal) {
                sendData = null;
                sendCrc = 0;
            }
        }
    }

    public static void onData(Session s, Envelope e) {
        if (s.isHost) return;
        long crc = e.l("crc");
        if (crc == 0 || crc != s.state.settings.wheelImageCrc || crc == texCrc) return;
        int i = e.i("i", 0), n = e.i("n", 1);
        if (n <= 0 || n > 64 || i < 0 || i >= n) return;
        if (parts == null || partialCrc != crc || parts.length != n) {
            parts = new byte[n][];
            partialCrc = crc;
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
        parts = null;
        if (crc(all) != crc) return; // corrupted: asked again in 10 s
        try {
            Path f = cacheFile(crc);
            Files.createDirectories(f.getParent());
            Files.write(f, all);
            load(crc, all);
        } catch (Exception ex) {
            HideAndSeekClient.LOG.warn("Could not save the wheel picture", ex);
        }
    }

    public static void reset() {
        parts = null;
        sendData = null;
        sendCrc = 0;
        lastRequest = 0;
    }
}
