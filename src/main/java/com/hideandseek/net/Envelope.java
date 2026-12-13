package com.hideandseek.net;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.UUID;

/** Wire format of every message (serialized as JSON, then encrypted). */
public final class Envelope {
    public int v = 1;
    public String t;      // type
    public UUID f;        // sender uuid
    public String k;      // sender public key (Ed25519, base64); the message is signed with it
    public String d;      // sender encryption key (X25519, base64), so others can seal messages to them
    public String x;      // body sealed for one receiver only (see Identity.seal); b is empty then
    public String n;      // sender name
    public String to;     // optional receiver uuid
    public long ts;       // sender wall clock
    public JsonElement b; // body

    public JsonObject body() {
        return b != null && b.isJsonObject() ? b.getAsJsonObject() : new JsonObject();
    }

    public double d(String key) {
        JsonObject o = body();
        return o.has(key) ? o.get(key).getAsDouble() : 0;
    }

    public int i(String key, int def) {
        JsonObject o = body();
        return o.has(key) ? o.get(key).getAsInt() : def;
    }

    public long l(String key) {
        JsonObject o = body();
        return o.has(key) ? o.get(key).getAsLong() : 0;
    }

    public String s(String key) {
        JsonObject o = body();
        return o.has(key) && !o.get(key).isJsonNull() ? o.get(key).getAsString() : null;
    }

    public boolean bool(String key) {
        JsonObject o = body();
        return o.has(key) && o.get(key).getAsBoolean();
    }
}
