package com.hideandseek.game;

import java.util.UUID;

public final class PlayerEntry {
    public UUID id;
    public String name;
    public boolean hasMod;
    public Role role = Role.HIDER;
    public boolean found;
    public boolean outside;
    /** From seek stage 1: which half of the area this hider is in (0 = unknown). */
    public int half;
    /** From seek stage 4: last known x, y, z (sent by the host so far-away players get a distance too). */
    public double[] pos;
    /** Seeker lottery tickets: +1 per round not picked, back to 1 when picked. */
    public int tickets = 1;

    public PlayerEntry() { }

    public PlayerEntry(UUID id, String name, boolean hasMod) {
        this.id = id;
        this.name = name;
        this.hasMod = hasMod;
    }
}
