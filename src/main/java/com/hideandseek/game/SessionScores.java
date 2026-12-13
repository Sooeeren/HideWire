package com.hideandseek.game;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import com.hideandseek.HideAndSeekClient;
import com.hideandseek.HnsConfig;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * Scores across rounds, saved per room (config/hideandseek/scores/ROOM.json) after every round.
 * A host who opens the same room code again gets everyone's score back when they rejoin.
 */
public final class SessionScores {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** One player's line in the file. */
    public static final class Line {
        public String name;
        public int score;
        public PlayerEntry.Stats stats = new PlayerEntry.Stats();
    }

    private SessionScores() { }

    private static Path file(String room) {
        return HnsConfig.dir().resolve("scores").resolve(room.replaceAll("[^A-Za-z0-9-]", "") + ".json");
    }

    public static void save(String room, GameState st) {
        List<Line> lines = new ArrayList<>();
        for (PlayerEntry p : st.players) {
            if (p.score == 0 && p.stats.rounds == 0) continue;
            Line l = new Line();
            l.name = p.name;
            l.score = p.score;
            l.stats = p.stats;
            lines.add(l);
        }
        if (lines.isEmpty()) return;
        lines.sort((a, b) -> b.score - a.score);
        try {
            Files.createDirectories(file(room).getParent());
            Files.writeString(file(room), GSON.toJson(lines), StandardCharsets.UTF_8);
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not save scores", e);
        }
    }

    public static List<Line> load(String room) {
        try {
            Path f = file(room);
            if (!Files.exists(f)) return List.of();
            List<Line> l = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), new TypeToken<List<Line>>() { }.getType());
            return l == null ? List.of() : l;
        } catch (Exception e) {
            HideAndSeekClient.LOG.warn("Could not read scores", e);
            return List.of();
        }
    }

    /** Host: a player joined; give them back their score from an earlier session in this room. */
    public static void restore(String room, PlayerEntry p) {
        for (Line l : load(room)) {
            if (l.name != null && l.name.equalsIgnoreCase(p.name) && p.score == 0 && p.stats.rounds == 0) {
                p.score = l.score;
                if (l.stats != null) p.stats = l.stats;
                return;
            }
        }
    }
}
