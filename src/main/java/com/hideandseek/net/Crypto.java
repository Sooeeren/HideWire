package com.hideandseek.net;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;

/** AES-GCM encryption with a key derived from the room code, so the public relay only sees noise. */
public final class Crypto {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final SecretKeySpec key;

    public Crypto(String roomCode) {
        try {
            PBEKeySpec spec = new PBEKeySpec(roomCode.toCharArray(),
                    "hideandseek-v1-salt".getBytes(StandardCharsets.UTF_8), 20000, 256);
            byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            this.key = new SecretKeySpec(k, "AES");
        } catch (Exception e) {
            throw new IllegalStateException("Could not derive room key", e);
        }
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

    public static String topicFor(String roomCode) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256")
                    .digest(("hns-topic:" + roomCode).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder("hideandseek/v1/");
            for (int i = 0; i < 12; i++) sb.append(String.format("%02x", h[i]));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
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
