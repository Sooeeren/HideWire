package com.hideandseek.game;

import com.hideandseek.net.Envelope;
import com.hideandseek.net.Msg;
import com.hideandseek.net.Session;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import java.util.Map;

/**
 * Room-only chat. Lines go through the relay (never through the Minecraft server)
 * and are printed into the normal chat window with a [Party] prefix.
 */
public final class PartyChat {
    public static final int MAX_LEN = 200;

    private PartyChat() { }

    /** Sends a line to everyone in the room. Returns false (and says why) if there is no room. */
    public static boolean send(String raw) {
        String text = clean(raw);
        if (text.isEmpty()) return false;
        Session s = Session.get();
        if (s == null) {
            print(Text.literal("You're not in a Hide & Seek room.").formatted(Formatting.GRAY));
            return false;
        }
        s.request(Msg.CHAT, Map.of("text", text));
        return true;
    }

    /** No formatting codes (they could fake system lines), no control characters, capped length. */
    public static String clean(String raw) {
        if (raw == null) return "";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '§') {
                i++; // skip the code character too
                continue;
            }
            if (Character.isISOControl(c)) continue;
            b.append(c);
        }
        String t = b.toString().strip();
        return t.length() > MAX_LEN ? t.substring(0, MAX_LEN) : t;
    }

    /** A chat line from the host: a player's message, or a system line (join/leave). */
    public static void onMessage(Session s, Envelope e) {
        if (e.bool("sys")) { // join/leave lines come from the host as translation keys
            String raw = e.s("text");
            if (raw != null && raw.startsWith("@[")) print(Tr.text(raw).copy().formatted(Formatting.GRAY, Formatting.ITALIC));
            else if (!clean(raw).isEmpty()) print(Text.literal(clean(raw)).formatted(Formatting.GRAY, Formatting.ITALIC));
            return;
        }
        String text = clean(e.s("text"));
        if (text.isEmpty()) return;
        String name = clean(e.s("name"));
        java.util.UUID id = null;
        try {
            if (e.s("id") != null) id = java.util.UUID.fromString(e.s("id"));
        } catch (IllegalArgumentException ignored) {
        }
        PlayerEntry p = s.state.playerFor(id, name);
        Formatting nameColor = p == null ? Formatting.WHITE
                : p.role == Role.SEEKER && s.state.phase != Phase.LOBBY ? Formatting.RED
                : p.role == Role.SPECTATOR || p.found ? Formatting.GRAY : Formatting.GREEN;
        print(Text.literal(name).formatted(nameColor)
                .append(Text.literal(": " + text).formatted(Formatting.WHITE)));
    }

    private static void print(MutableText body) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.inGameHud == null) return;
        mc.inGameHud.getChatHud().addMessage(Text.literal("[Party] ").formatted(Formatting.AQUA).append(body));
    }
}
