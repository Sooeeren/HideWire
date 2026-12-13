package com.hideandseek.ui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.hideandseek.HideAndSeekClient;
import com.hideandseek.HnsConfig;
import com.hideandseek.game.SeekStages;
import com.hideandseek.game.Settings;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Saved game-setting presets (config/hideandseek/presets/NAME.json) and a few built-in ones. */
public final class Presets {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    public static final List<String> BUILT_IN = List.of("Classic", "Party", "Quick round", "Big group");

    private Presets() { }

    private static Path dir() {
        return HnsConfig.dir().resolve("presets");
    }

    public static Settings builtIn(String name) {
        Settings c = new Settings();
        switch (name) {
            case "Party" -> {
                c.powerups = Settings.Powerups.TIMED;
                c.coins = 15;
                c.puzzle = true;
                c.props = true;
                c.events = new ArrayList<>(List.of(SeekStages.CHECKPOINTS, SeekStages.SPLIT, SeekStages.CAPTURE,
                        SeekStages.BOUNTY, SeekStages.TAUNT_ALL, SeekStages.NO_SNEAK));
                c.eventSeconds = 180;
                c.seekSeconds = 1200;
            }
            case "Quick round" -> {
                c.hideSeconds = 45;
                c.seekSeconds = 300;
                c.eventSeconds = 60;
                c.gather = false;
                c.pickMode = Settings.PickMode.RANDOM;
                c.readyCheck = false;
            }
            case "Big group" -> {
                c.seekers = 2;
                c.shrink = true;
                c.ballAmmo = 5;
                c.events = new ArrayList<>(List.of(SeekStages.SPLIT, SeekStages.SEEKER_BEACON, SeekStages.THIRD_PERSON,
                        SeekStages.SONAR, SeekStages.NO_SNEAK));
            }
            default -> { }
        }
        return c;
    }

    public static String describe(String name) {
        return switch (name) {
            case "Party" -> "Powerups, coins, the puzzle, prop disguises and task events.";
            case "Quick round" -> "5 minute rounds, events every minute, random area, no travel phase.";
            case "Big group" -> "Two seekers, a shrinking zone, more tag balls.";
            default -> "The standard rules, nothing extra.";
        };
    }

    /** Copies every rule from a preset, but keeps the host's wheel picture. */
    public static void apply(Settings into, Settings from) {
        for (Field f : Settings.class.getFields()) {
            if (Modifier.isStatic(f.getModifiers()) || f.getName().startsWith("wheel")) continue;
            try {
                Object v = f.get(from);
                if (v instanceof List<?> l) v = new ArrayList<>(l);
                f.set(into, v);
            } catch (IllegalAccessException ignored) {
            }
        }
    }

    public static List<String> savedNames() {
        List<String> out = new ArrayList<>();
        if (!Files.isDirectory(dir())) return out;
        try (Stream<Path> s = Files.list(dir())) {
            s.filter(p -> p.getFileName().toString().endsWith(".json")).sorted()
                    .forEach(p -> out.add(p.getFileName().toString().replaceAll("\\.json$", "")));
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not list presets", e);
        }
        return out;
    }

    private static String fileName(String name) {
        String clean = name.trim().replaceAll("[^A-Za-z0-9 _-]", "");
        return clean.isEmpty() ? "preset" : clean;
    }

    public static void save(String name, Settings c) {
        try {
            Files.createDirectories(dir());
            Settings copy = new Settings();
            apply(copy, c);
            Files.writeString(dir().resolve(fileName(name) + ".json"), GSON.toJson(copy), StandardCharsets.UTF_8);
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not save preset", e);
        }
    }

    public static Settings load(String name) {
        try {
            return GSON.fromJson(Files.readString(dir().resolve(fileName(name) + ".json"), StandardCharsets.UTF_8), Settings.class);
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not load preset", e);
            return null;
        }
    }

    public static void delete(String name) {
        try {
            Files.deleteIfExists(dir().resolve(fileName(name) + ".json"));
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not delete preset", e);
        }
    }
}
