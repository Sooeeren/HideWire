package com.hideandseek.game;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

/**
 * Messages the host sends to everyone (toasts, chat lines, results) travel as a translation key plus arguments,
 * so every player reads them in their own language. Encoded as "@" followed by a JSON array: [key, arg, ...];
 * an argument can itself be such an array (a translated piece, like a powerup name).
 */
public final class Tr {
    private Tr() { }

    /** Host side: a translatable message. Arguments that are themselves Tr strings stay translatable. */
    public static String t(String key, Object... args) {
        JsonArray a = new JsonArray();
        a.add(key);
        for (Object o : args) a.add(arg(o));
        return "@" + a;
    }

    private static JsonElement arg(Object o) {
        if (o instanceof String s && s.startsWith("@[")) {
            try {
                return JsonParser.parseString(s.substring(1));
            } catch (Exception ignored) {
            }
        }
        if (o instanceof Number n) return new JsonPrimitive(n);
        return new JsonPrimitive(String.valueOf(o));
    }

    /** Client side: the text in this player's language (plain strings pass through unchanged). */
    public static String show(String s) {
        if (s == null || !s.startsWith("@[")) return s;
        try {
            return render(JsonParser.parseString(s.substring(1)));
        } catch (Exception e) {
            return s;
        }
    }

    /**
     * The same as a chat Text that is translated when it's drawn, so a message that arrives
     * before the language files have loaded still shows up in the right language.
     */
    public static net.minecraft.text.Text text(String s) {
        if (s == null || !s.startsWith("@[")) return net.minecraft.text.Text.literal(s == null ? "" : s);
        try {
            return textOf(JsonParser.parseString(s.substring(1)));
        } catch (Exception e) {
            return net.minecraft.text.Text.literal(s);
        }
    }

    private static net.minecraft.text.Text textOf(JsonElement e) {
        if (!e.isJsonArray()) return net.minecraft.text.Text.literal(e.getAsString());
        JsonArray a = e.getAsJsonArray();
        Object[] args = new Object[a.size() - 1];
        for (int i = 1; i < a.size(); i++) {
            JsonElement x = a.get(i);
            args[i - 1] = x.isJsonArray() ? textOf(x) : x.getAsString();
        }
        return net.minecraft.text.Text.translatable(a.get(0).getAsString(), args);
    }

    private static String render(JsonElement e) {
        if (!e.isJsonArray()) return e.getAsString();
        JsonArray a = e.getAsJsonArray();
        String key = a.get(0).getAsString();
        Object[] args = new Object[a.size() - 1];
        for (int i = 1; i < a.size(); i++) {
            JsonElement x = a.get(i);
            args[i - 1] = x.isJsonArray() ? render(x) : x.isJsonPrimitive() && x.getAsJsonPrimitive().isNumber() ? x.getAsNumber() : x.getAsString();
        }
        return net.minecraft.client.resource.language.I18n.translate(key, args);
    }
}
