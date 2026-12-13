package com.hideandseek;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class HnsConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static HnsConfig instance;

    /** MQTT relay. Any broker works; tcp://, ssl://, ws:// and wss:// URIs are supported. */
    public String broker = "tcp://broker.hivemq.com:1883";
    public String activePack = "";
    public String lastRoom = "";
    /** Host: last custom wheel picture (file in config/hideandseek/wheel/) and how it's drawn. */
    public String wheelImage;
    public com.hideandseek.game.Settings.WheelStyle wheelStyle;
    /** HUD pieces moved by the player: id -> {dx, dy} in GUI pixels (see ui.HudLayout). */
    public java.util.Map<String, int[]> hudOffsets = new java.util.HashMap<>();

    public static Path dir() {
        return FabricLoader.getInstance().getConfigDir().resolve("hideandseek");
    }

    public static HnsConfig get() {
        if (instance == null) load();
        return instance;
    }

    public static void load() {
        Path p = dir().resolve("config.json");
        try {
            if (Files.exists(p)) {
                instance = GSON.fromJson(Files.readString(p, StandardCharsets.UTF_8), HnsConfig.class);
            }
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not read config, using defaults", e);
        }
        if (instance == null) instance = new HnsConfig();
    }

    public static void save() {
        try {
            Files.createDirectories(dir());
            Files.writeString(dir().resolve("config.json"), GSON.toJson(get()), StandardCharsets.UTF_8);
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not save config", e);
        }
    }
}
