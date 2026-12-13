package com.hideandseek.net;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

/**
 * AES-GCM encryption so the public relay only sees noise.
 * <p>
 * The room code is stretched once with PBKDF2, and both the AES key and the MQTT topic are expanded
 * from that one secret (HKDF-Expand). The topic therefore gives away nothing cheaper to brute-force
 * than the key itself: guessing a code from the topic costs the full PBKDF2 work per guess.
 */
public final class Crypto {
    /** Part of the topic: rooms of incompatible versions never meet on the relay. */
    public static final String PROTOCOL = "v2";
    private static final int ITERATIONS = 100_000;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final SecretKeySpec key;
    public final String topic;

    public Crypto(String roomCode) {
        try {
            PBEKeySpec spec = new PBEKeySpec(roomCode.toCharArray(),
                    ("hideandseek-" + PROTOCOL + "-salt").getBytes(StandardCharsets.UTF_8), ITERATIONS, 256);
            byte[] prk = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            this.key = new SecretKeySpec(expand(prk, "hns aes key"), "AES");
            byte[] t = expand(prk, "hns mqtt topic");
            StringBuilder sb = new StringBuilder("hideandseek/" + PROTOCOL + "/");
            for (int i = 0; i < 16; i++) sb.append(String.format("%02x", t[i]));
            this.topic = sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("Could not derive room key", e);
        }
    }

    /** HKDF-Expand (RFC 5869) for one 32-byte block. */
    private static byte[] expand(byte[] prk, String info) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(prk, "HmacSHA256"));
        mac.update(info.getBytes(StandardCharsets.UTF_8));
        mac.update((byte) 1);
        return mac.doFinal();
    }

    public byte[] encrypt(byte[] plain) {
        try {
            byte[] iv = new byte[12];
            RANDOM.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain);
            byte[] out = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(ct, 0, out, iv.length, ct.length);
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("Encrypt failed", e);
        }
    }

    /** @return plaintext, or null if the message was not encrypted with this room's key. */
    public byte[] decrypt(byte[] data) {
        if (data == null || data.length < 13) return null;
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, data, 0, 12));
            return c.doFinal(data, 12, data.length - 12);
        } catch (Exception e) {
            return null;
        }
    }

    private static final String LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ";

    public static String newRoomCode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) sb.append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length())));
        sb.append('-');
        for (int i = 0; i < 4; i++) sb.append(RANDOM.nextInt(10));
        return sb.toString();
    }

    public static String normalizeCode(String raw) {
        String s = raw.trim().toUpperCase().replaceAll("[^A-Z0-9]", "");
        if (s.length() == 8) s = s.substring(0, 4) + "-" + s.substring(4);
        return s;
    }
}
