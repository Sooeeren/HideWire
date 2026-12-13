package com.hideandseek.game;

import java.util.UUID;

/**
 * What the host's game logic needs from the room: the shared state, who we are, and a way to send.
 * The real room is net.Session; tests use a fake.
 */
public interface HostLink {
    GameState state();

    UUID selfId();

    String selfName();

    /** Room code. */
    String code();

    /** Host -> everyone (to == null) or one player. */
    void broadcast(String type, Object body, UUID to);

    /** Host -> one player, sealed so nobody else in the room can read it. */
    void sendPrivate(String type, Object body, UUID to);

    /** A message only the host sees (for things only the host clicked). */
    void localToast(String text, int color);

    /** This player's public signing and encryption keys. */
    String publicKey();

    String dhPublicKey();

    /** Mod version, e.g. "1.9.0". */
    String modVersion();
}
