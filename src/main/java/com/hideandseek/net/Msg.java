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
    public static final String READY = "ready";
    /** Use a powerup: item, and for aimed ones the target x/y/z. */
    public static final String USE_ITEM = "use_item";
    /** Prop hunt: pick a disguise (null = yourself). */
    public static final String DISGUISE = "disguise";
    /** Wiring puzzle: state "open" (sent every 2 s while it's on screen) or "done". */
    public static final String PUZZLE = "puzzle";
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
    /** Seek stage 4: rounded distances from the receiver to the other players (sent to each player on their own). */
    public static final String DISTANCES = "distances";
    /** Seek phase: the hiding spot the host recorded for you (only you get yours). */
    public static final String SPOT = "spot";
    public static final String DECOY = "decoy";
    public static final String DECOY_GONE = "decoy_gone";
    public static final String SMOKE = "smoke";
    /** Private to the player who used the powerup. */
    public static final String RADAR = "radar";
    public static final String HEARTBEAT = "heartbeat";
    public static final String FOOTPRINTS = "footprints";
    /** Private: which checkpoints you've reached (indexes). */
    public static final String VISITED = "visited";
    /** End of round: everyone's trails and hiding spots, for the reveal map. */
    public static final String TRAILS = "trails";

    private static final Set<String> REQUESTS = Set.of(JOIN, LEAVE, PING, VOTE, POS, OUT, BACK_IN, TAUNT_REQ, FOUND_CLAIM, SELF_FOUND, TILE_REQ, FLYING, THROW, FREECAM, CHAT, WHEEL_REQ, READY, USE_ITEM, DISGUISE, PUZZLE);

    public static boolean isRequest(String type) {
        return REQUESTS.contains(type);
    }

    private Msg() { }
}
