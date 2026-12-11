package com.hideandseek.game;

public enum Phase {
    LOBBY("Lobby", 0xFFAAAAAA),
    SPIN("Spinning the wheel", 0xFFFFD54F),
    PICK_AREA("Choosing the area", 0xFF4FC3F7),
    GATHER("Go to the area", 0xFF81C784),
    HIDE("HIDE!", 0xFF66BB6A),
    SEEK("SEEK!", 0xFFEF5350),
    REVEAL("Round over", 0xFFBA68C8);

    public final String label;
    public final int color;

    Phase(String label, int color) {
        this.label = label;
        this.color = color;
    }
}
