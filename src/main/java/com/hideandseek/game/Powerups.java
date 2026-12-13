package com.hideandseek.game;

import java.util.List;

/** Powerup names and what they do. The host hands them out and applies them; see PowerupClient for the visible side. */
public final class Powerups {
    // hider powerups
    public static final String GHOST = "ghost", DECOY = "decoy", VENTRILOQUIST = "ventriloquist", SMOKE = "smoke",
            SHIELD = "shield", RADAR = "radar", SLOW = "slow";
    // seeker powerups
    public static final String SONAR = "sonar", HEARTBEAT = "heartbeat", XRAY = "xray", FOOTPRINTS = "footprints",
            SCATTER = "scatter", SCANNER = "scanner";

    public static final List<String> HIDER = List.of(GHOST, DECOY, VENTRILOQUIST, SMOKE, SHIELD, RADAR, SLOW);
    public static final List<String> SEEKER = List.of(SONAR, HEARTBEAT, XRAY, FOOTPRINTS, SCATTER, SCANNER);
    public static final int MAX_HELD = 2;

    /** How long timed effects last, in ms. */
    public static final long GHOST_MS = 8000, SHIELD_MS = 10000, RADAR_MS = 5000, SLOW_MS = 5000,
            HEARTBEAT_MS = 20000, XRAY_MS = 3000, SCATTER_MS = 60000, SMOKE_MS = 7000, DECOY_MS = 90000;
    public static final double VENTRILOQUIST_RANGE = 30, DECOY_RANGE = 6, SMOKE_RADIUS = 4.5, SCANNER_RANGE = 40;

    private Powerups() { }

    /** The powerup's name in this player's language. */
    public static String name(String id) {
        String key = "hideandseek.powerup." + id;
        if (net.minecraft.client.resource.language.I18n.hasTranslation(key)) return net.minecraft.client.resource.language.I18n.translate(key);
        return englishName(id);
    }

    private static String englishName(String id) {
        return switch (id) {
            case GHOST -> "Ghost";
            case DECOY -> "Decoy";
            case VENTRILOQUIST -> "Ventriloquist";
            case SMOKE -> "Smoke bomb";
            case SHIELD -> "Shield";
            case RADAR -> "Radar";
            case SLOW -> "Slow seekers";
            case SONAR -> "Sonar";
            case HEARTBEAT -> "Heartbeat";
            case XRAY -> "X-ray";
            case FOOTPRINTS -> "Footprints";
            case SCATTER -> "Scatter shot";
            case SCANNER -> "Scanner";
            default -> id;
        };
    }

    public static String describe(String id) {
        return switch (id) {
            case GHOST -> "Invisible to seekers for 8 s (faint footsteps give you away).";
            case DECOY -> "A copy of you where you look. Seekers who tag it waste their time.";
            case VENTRILOQUIST -> "A loud taunt where you look, up to 30 blocks away.";
            case SMOKE -> "A smoke cloud here: seekers inside are blinded for 4 s.";
            case SHIELD -> "The next tag within 10 s doesn't count.";
            case RADAR -> "Shows which way the nearest seeker is, for 5 s.";
            case SLOW -> "All seekers move at 60% speed for 5 s.";
            case SONAR -> "Every hider makes a short sound where they are.";
            case HEARTBEAT -> "A heartbeat that beats faster the closer a hider is, for 20 s.";
            case XRAY -> "Hiders are outlined through walls for 3 s.";
            case FOOTPRINTS -> "Shows where hiders walked in the last 30 s.";
            case SCATTER -> "Your next throw sends 5 tag balls in a cone.";
            case SCANNER -> "Tells you how many hiders are within 40 blocks.";
            default -> "";
        };
    }

    /** Does this powerup need a spot you're looking at? */
    public static boolean aimed(String id) {
        return DECOY.equals(id) || VENTRILOQUIST.equals(id);
    }
}
