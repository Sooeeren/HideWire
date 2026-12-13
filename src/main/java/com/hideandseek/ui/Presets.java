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
    public static final List<String> BUILT_IN = List.of("Classic", "Party", "Quick round", "Big group", "Prop hunt",
            "Infection", "Sardines", "Team battle", "Hot potato", "Chaos");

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
            case "Prop hunt" -> {
                c.props = true;
                c.propsAny = true;
                c.hideSeconds = 60;
                c.seekSeconds = 600;
                c.eventSeconds = 120;
                c.events = new ArrayList<>(List.of(SeekStages.TAUNT_ALL, SeekStages.SONAR, SeekStages.BOUNTY, SeekStages.SEEKER_BEACON));
            }
            case "Infection" -> {
                c.mode = Settings.Mode.INFECTION;
                c.seekSeconds = 900;
                c.eventSeconds = 180;
                c.events = new ArrayList<>(List.of(SeekStages.SPLIT, SeekStages.TAUNT_ALL, SeekStages.SONAR, SeekStages.NO_SNEAK));
            }
            case "Sardines" -> {
                c.mode = Settings.Mode.SARDINES;
                c.hideSeconds = 90;
                c.seekSeconds = 900;
                c.eventSeconds = 240;
                c.events = new ArrayList<>(List.of(SeekStages.SONAR, SeekStages.SPLIT, SeekStages.SONAR));
            }
            case "Team battle" -> {
                c.mode = Settings.Mode.TEAMS;
                c.powerups = Settings.Powerups.TIMED;
                c.seekSeconds = 900;
                c.eventSeconds = 180;
                c.events = new ArrayList<>(List.of(SeekStages.CAPTURE, SeekStages.BOUNTY, SeekStages.SONAR, SeekStages.NO_SNEAK));
            }
            case "Hot potato" -> {
                c.mode = Settings.Mode.HOT_POTATO;
                c.hideSeconds = 30;
                c.seekSeconds = 300;
                c.gather = false;
                c.pickMode = Settings.PickMode.RANDOM;
                c.eventSeconds = 60;
                c.events = new ArrayList<>(List.of(SeekStages.SONAR, SeekStages.NO_SNEAK));
            }
            case "Chaos" -> {
                c.powerups = Settings.Powerups.TIMED;
                c.powerupEvery = 60;
                c.coins = 20;
                c.puzzle = true;
                c.props = true;
                c.propsAny = true;
                c.shrink = true;
                c.seekers = 2;
                c.randomEvents = true;
                c.eventCount = 6;
                c.eventSeconds = 90;
                c.events = new ArrayList<>(java.util.Arrays.stream(SeekStages.ALL).boxed().toList());
            }
            default -> { }
        }
        return c;
    }

    public static String describe(String name) {
        return switch (name) {
            case "Party" -> "Powerups, coins, the puzzle, prop disguises and task events.";
            case "Quick round" -> "5 minute rounds, events every minute, random area, no travel phase.";
            case "Big group" -> "Two seekers, a shrinking zone, 5 tag balls each.";
            case "Prop hunt" -> "Hiders turn into any block or mob (even an ender dragon). Lots of taunts and sonar pings.";
            case "Infection" -> "Found hiders become seekers. 15 minutes.";
            case "Sardines" -> "One player hides, everyone else looks; finders hide with them.";
            case "Team battle" -> "Red vs blue with powerups, capture zones and bounties.";
            case "Hot potato" -> "Short, fast rounds: tag someone to pass it on.";
            case "Chaos" -> "Everything on: powerups every minute, any disguise, two seekers, a shrinking zone and random events.";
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
