package com.hideandseek.game;

public final class Settings {
    /** NORMAL: found hiders are out and just walk around. INFECTION: found hiders become seekers. */
    /**
     * NORMAL: found hiders are out. INFECTION: found hiders become seekers. SARDINES: one player hides, whoever
     * finds them joins them, the last seeker loses. TEAMS: two teams hide and hunt each other at once, for points.
     * HOT_POTATO: tagging someone makes them the seeker and you a hider again; don't be it when time runs out.
     */
    public enum Mode { NORMAL, INFECTION, SARDINES, TEAMS, HOT_POTATO }
    public enum PickMode { VOTE, HOST, RANDOM }
    public enum OutPenalty { WARN, REVEAL, FOUND }
    /** WHOLE: one picture across the whole wheel. REPEAT: the picture in every slice. */
    public enum WheelStyle { WHOLE, REPEAT }

    public Mode mode = Mode.NORMAL;
    public int hideSeconds = 90;
    public int seekSeconds = 1500;
    /** Seek-phase events (see SeekStages): which ones, in which order, how often. */
    public boolean seekStages = true;
    public java.util.List<Integer> events = new java.util.ArrayList<>(java.util.List.of(
            SeekStages.SPLIT, SeekStages.THIRD_PERSON, SeekStages.FIRST_PERSON, SeekStages.NO_SNEAK));
    public int eventSeconds = 300;
    /** Pick eventCount events at random from the list each round instead of running them in order. */
    public boolean randomEvents;
    public int eventCount = 4;
    /** How many seekers the wheel picks (it spins once per seeker). */
    public int seekers = 1;
    /** Everyone with the mod has to press Ready before the host can start. */
    public boolean readyCheck = true;
    public int voteSeconds = 30;
    public PickMode pickMode = PickMode.VOTE;
    public boolean gather = true;
    /** Travel phase length in seconds; hiding starts by itself after this (or earlier when everyone is in the area). */
    public int travelSeconds = 60;
    /** Fair odds: your chance to become seeker grows each round you aren't picked, and resets when you are. */
    public boolean fairOdds = true;
    /** The seeker can throw tag balls (R) to find hiders from a distance. */
    public boolean tagBall = true;
    public int forcedTauntEvery = 120; // seconds, 0 = off
    public int outGrace = 10;
    public OutPenalty outPenalty = OutPenalty.REVEAL;
    /** Seek phase: tell everyone when a hider moves this many blocks away from where they hid. 0 = off. */
    public int spotRadius = 15;
    /** Hide and seek phases: seekers show up on everyone's area map (M). */
    public boolean seekersOnMap = true;
    /** Custom wheel picture chosen by the host: file name (for the host's menu) and CRC of the shared PNG. 0 = none. */
    public String wheelImage;
    public long wheelImageCrc;
    public WheelStyle wheelStyle = WheelStyle.WHOLE;
    public boolean excludeLastSeeker = true;
    public boolean hostPlays = true;

    /** Tag balls a seeker holds (0 = unlimited, only the short cooldown) and seconds until a used one comes back. */
    public int ballAmmo = 0; // 0 = unlimited
    public int ballRecharge = 20;
    /** Taunts score points: louder ones and a nearer seeker score more. */
    public boolean tauntPoints = true;
    /** Found players see hiders outlined and can watch other players. */
    public boolean spectate = true;

    public enum Powerups { OFF, TASKS, TIMED }
    public Powerups powerups = Powerups.OFF;
    public int powerupEvery = 120;
    /** Coins scattered in the area at the start of the seek phase (0 = off). */
    public int coins;
    /** Hiders may do the wiring puzzle for points and a powerup. */
    public boolean puzzle;
    /** Checkpoint task: how many checkpoints, and how long hiders have. */
    public int checkpoints = 4;
    public int checkpointSeconds = 90;
    /** Prop hunt: hiders can disguise as a block or animal. */
    public boolean props;
    /** Prop hunt: any block or mob in the game (ender dragon included), not just the short list. */
    public boolean propsAny;
    /** A circle around the area shrinks during the seek phase, to shrinkTo percent of its size. */
    public boolean shrink;
    public int shrinkTo = 40;
}
