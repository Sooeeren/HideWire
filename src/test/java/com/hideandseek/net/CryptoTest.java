package com.hideandseek.net;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class CryptoTest {
    @Test
    void roundTripAndWrongKey() {
        Crypto a = new Crypto("WOLF-4821"), b = new Crypto("WOLF-4822");
        byte[] ct = a.encrypt("hello".getBytes(StandardCharsets.UTF_8));
        assertEquals("hello", new String(a.decrypt(ct), StandardCharsets.UTF_8));
        assertNull(b.decrypt(ct), "another room's key can't read it");
        ct[20] ^= 1;
        assertNull(a.decrypt(ct), "tampered messages are rejected");
    }

    @Test
    void topicIsStablePerCodeAndGivesNothingAway() {
        String t1 = new Crypto("WOLF-4821").topic, t2 = new Crypto("WOLF-4821").topic, t3 = new Crypto("WOLF-4822").topic;
        assertEquals(t1, t2);
        assertNotEquals(t1, t3);
        assertTrue(t1.startsWith("hideandseek/" + Crypto.PROTOCOL + "/"));
        assertFalse(t1.contains("WOLF"));
    }

    @Test
    void ivsAreRandom() {
        Crypto c = new Crypto("ABCD-1234");
        byte[] p = "x".getBytes(StandardCharsets.UTF_8);
        assertNotEquals(java.util.Arrays.toString(java.util.Arrays.copyOf(c.encrypt(p), 12)),
                java.util.Arrays.toString(java.util.Arrays.copyOf(c.encrypt(p), 12)));
    }

    @Test
    void normalizeCode() {
        assertEquals("WOLF-4821", Crypto.normalizeCode(" wolf4821 "));
        assertEquals("WOLF-4821", Crypto.normalizeCode("wolf-4821"));
        assertTrue(Crypto.newRoomCode().matches("[A-Z]{4}-[0-9]{4}"));
    }
}
