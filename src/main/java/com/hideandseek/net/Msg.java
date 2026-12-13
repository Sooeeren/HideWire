package com.hideandseek.net;

import java.util.Set;

/** Message type names. Requests go client -> host, events go host -> clients. */
public final class Msg {
    // requests
    public static final String JOIN = "join";
    public static final String LEAVE = "leave";
    public static final String PING = "ping";
    public static final String VOTE = "vote";
    public static final String POS = "pos";
    public static final String OUT = "out";
    public static final String BACK_IN = "back_in";
    public static final String TAUNT_REQ = "taunt_req";
    public static final String FOUND_CLAIM = "found_claim";
    public static final String SELF_FOUND = "self_found";
    public static final String TILE_REQ = "tile_req";
    public static final String FLYING = "flying";
    public static final String THROW = "throw";
    public static final String FREECAM = "freecam";
    public static final String CHAT = "chat";
    public static final String WHEEL_REQ = "wheel_req";
    // events
    public static final String SNAPSHOT = "snapshot";
    public static final String PONG = "pong";
    public static final String TOAST = "toast";
    public static final String TAUNT = "taunt";
    public static final String FOUND = "found";
    public static final String REVEAL_POS = "reveal_pos";
    public static final String HOST_LEFT = "host_left";
    public static final String TILE_INDEX = "tile_index";
    public static final String TILE_DATA = "tile_data";
    public static final String THROWN = "thrown";
    /** A party chat line, or a system line (join/leave) when "sys" is true. */
    public static final String CHAT_MSG = "chat_msg";
    /** A piece of the host's wheel picture. */
    public static final String WHEEL_DATA = "wheel_data";

    private static final Set<String> REQUESTS = Set.of(JOIN, LEAVE, PING, VOTE, POS, OUT, BACK_IN, TAUNT_REQ, FOUND_CLAIM, SELF_FOUND, TILE_REQ, FLYING, THROW, FREECAM, CHAT, WHEEL_REQ);

    public static boolean isRequest(String type) {
        return REQUESTS.contains(type);
    }

    private Msg() { }
}
