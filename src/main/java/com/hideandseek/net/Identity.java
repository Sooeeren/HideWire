package com.hideandseek.net;

import com.hideandseek.HideAndSeekClient;
import com.hideandseek.HnsConfig;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.*;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * This install's Ed25519 key pair. Every message is signed with it, and the host remembers each
 * player's public key, so nobody in the room can send requests in another player's name.
 * The key is kept in config/hideandseek/identity.key, so a player who restarts the game keeps it.
 */
public final class Identity {
    private static final int SIG_LEN = 64;
    private static KeyPair pair;
    private static String publicB64;
    private static final Map<String, PublicKey> KNOWN = new ConcurrentHashMap<>();

    private Identity() { }

    private static synchronized KeyPair pair() {
        if (pair != null) return pair;
        Path file = HnsConfig.dir().resolve("identity.key");
        try {
            KeyFactory kf = KeyFactory.getInstance("Ed25519");
            if (Files.exists(file)) {
                String[] parts = Files.readString(file).trim().split(":");
                PrivateKey priv = kf.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(parts[0])));
                PublicKey pub = kf.generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(parts[1])));
                pair = new KeyPair(pub, priv);
            }
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not read identity key, making a new one", e);
            pair = null;
        }
        if (pair == null) {
            try {
                pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
                Files.createDirectories(file.getParent());
                Files.writeString(file, Base64.getEncoder().encodeToString(pair.getPrivate().getEncoded()) + ":"
                        + Base64.getEncoder().encodeToString(pair.getPublic().getEncoded()));
            } catch (Exception e) {
                if (pair == null) throw new IllegalStateException("Ed25519 is not available", e);
                HideAndSeekClient.LOG.warn("Could not save identity key", e);
            }
        }
        publicB64 = Base64.getEncoder().encodeToString(pair.getPublic().getEncoded());
        return pair;
    }

    /** Our public key (X.509, base64), sent in every message. */
    public static String publicKey() {
        pair();
        return publicB64;
    }

    /** @return the 64-byte signature followed by the data. */
    public static byte[] sign(byte[] data) {
        try {
            Signature sig = Signature.getInstance("Ed25519");
            sig.initSign(pair().getPrivate());
            sig.update(data);
            byte[] s = sig.sign();
            byte[] out = new byte[s.length + data.length];
            System.arraycopy(s, 0, out, 0, s.length);
            System.arraycopy(data, 0, out, s.length, data.length);
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("Sign failed", e);
        }
    }

    /** The data part of a signed message, or null if it is too short to be one. */
    public static byte[] payload(byte[] signed) {
        if (signed == null || signed.length <= SIG_LEN) return null;
        byte[] out = new byte[signed.length - SIG_LEN];
        System.arraycopy(signed, SIG_LEN, out, 0, out.length);
        return out;
    }

    // ------------------------------------------------------------------ pairwise encryption (X25519)

    private static KeyPair dh;
    private static String dhPublicB64;
    private static final Map<String, javax.crypto.spec.SecretKeySpec> PAIR_KEYS = new ConcurrentHashMap<>();

    private static synchronized KeyPair dh() {
        if (dh != null) return dh;
        Path file = HnsConfig.dir().resolve("identity-dh.key");
        try {
            KeyFactory kf = KeyFactory.getInstance("XDH");
            if (Files.exists(file)) {
                String[] parts = Files.readString(file).trim().split(":");
                dh = new KeyPair(kf.generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(parts[1]))),
                        kf.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(parts[0]))));
            }
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not read encryption key, making a new one", e);
            dh = null;
        }
        if (dh == null) {
            try {
                KeyPairGenerator g = KeyPairGenerator.getInstance("XDH");
                g.initialize(new java.security.spec.NamedParameterSpec("X25519"));
                dh = g.generateKeyPair();
                Files.createDirectories(file.getParent());
                Files.writeString(file, Base64.getEncoder().encodeToString(dh.getPrivate().getEncoded()) + ":"
                        + Base64.getEncoder().encodeToString(dh.getPublic().getEncoded()));
            } catch (Exception e) {
                if (dh == null) throw new IllegalStateException("X25519 is not available", e);
                HideAndSeekClient.LOG.warn("Could not save encryption key", e);
            }
        }
        dhPublicB64 = Base64.getEncoder().encodeToString(dh.getPublic().getEncoded());
        return dh;
    }

    /** Our X25519 public key (base64), sent in every message so others can seal messages to us. */
    public static String dhPublicKey() {
        dh();
        return dhPublicB64;
    }

    /** AES key shared with one other player (the same on both sides). */
    private static javax.crypto.spec.SecretKeySpec pairKey(String peerDhB64) throws Exception {
        javax.crypto.spec.SecretKeySpec k = PAIR_KEYS.get(peerDhB64);
        if (k != null) return k;
        PublicKey peer = KeyFactory.getInstance("XDH").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(peerDhB64)));
        javax.crypto.KeyAgreement ka = javax.crypto.KeyAgreement.getInstance("XDH");
        ka.init(dh().getPrivate());
        ka.doPhase(peer, true);
        byte[] secret = ka.generateSecret();
        javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
        mac.init(new javax.crypto.spec.SecretKeySpec(secret, "HmacSHA256"));
        mac.update("hns pair key".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        mac.update((byte) 1);
        k = new javax.crypto.spec.SecretKeySpec(mac.doFinal(), "AES");
        if (PAIR_KEYS.size() > 512) PAIR_KEYS.clear();
        PAIR_KEYS.put(peerDhB64, k);
        return k;
    }

    private static final SecureRandom RANDOM = new SecureRandom();

    /** Encrypts for one player: only they (and we) can read it. Base64 of IV + ciphertext, or null on error. */
    public static String seal(String peerDhB64, byte[] plain) {
        try {
            byte[] iv = new byte[12];
            RANDOM.nextBytes(iv);
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            c.init(javax.crypto.Cipher.ENCRYPT_MODE, pairKey(peerDhB64), new javax.crypto.spec.GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal(plain);
            byte[] out = new byte[12 + ct.length];
            System.arraycopy(iv, 0, out, 0, 12);
            System.arraycopy(ct, 0, out, 12, ct.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (Exception e) {
            return null;
        }
    }

    /** Opens a message another player sealed for us; null if it wasn't for us. */
    public static byte[] open(String peerDhB64, String sealed) {
        if (peerDhB64 == null || sealed == null) return null;
        try {
            byte[] data = Base64.getDecoder().decode(sealed);
            if (data.length < 13) return null;
            javax.crypto.Cipher c = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding");
            c.init(javax.crypto.Cipher.DECRYPT_MODE, pairKey(peerDhB64), new javax.crypto.spec.GCMParameterSpec(128, data, 0, 12));
            return c.doFinal(data, 12, data.length - 12);
        } catch (Exception e) {
            return null;
        }
    }

    /** Does the signature at the start of {@code signed} match {@code publicKeyB64}? */
    public static boolean verify(String publicKeyB64, byte[] signed) {
        if (publicKeyB64 == null || signed == null || signed.length <= SIG_LEN) return false;
        try {
            PublicKey pk = KNOWN.get(publicKeyB64);
            if (pk == null) {
                pk = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(publicKeyB64)));
                if (KNOWN.size() > 512) KNOWN.clear();
                KNOWN.put(publicKeyB64, pk);
            }
            Signature sig = Signature.getInstance("Ed25519");
            sig.initVerify(pk);
            sig.update(signed, SIG_LEN, signed.length - SIG_LEN);
            byte[] s = new byte[SIG_LEN];
            System.arraycopy(signed, 0, s, 0, SIG_LEN);
            return sig.verify(s);
        } catch (Exception e) {
            return false;
        }
    }
}
