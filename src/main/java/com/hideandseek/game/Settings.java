package com.hideandseek.game;

public final class Settings {
    /** NORMAL: found hiders are out and just walk around. INFECTION: found hiders become seekers. */
    public enum Mode { NORMAL, INFECTION }
    public enum PickMode { VOTE, HOST, RANDOM }
    public enum OutPenalty { WARN, REVEAL, FOUND }
    /** WHOLE: one picture across the whole wheel. REPEAT: the picture in every slice. */
    public enum WheelStyle { WHOLE, REPEAT }

    public Mode mode = Mode.NORMAL;
    public int hideSeconds = 90;
    public int seekSeconds = 1500;
    /** Seek-phase events every 5 minutes: split the area, screenshots, distances + no sneaking. */
    public boolean seekStages = true;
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
}
