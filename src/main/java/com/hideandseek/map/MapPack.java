package com.hideandseek.map;

import java.util.ArrayList;
import java.util.List;

/** A saved map: the zones for one server/dimension. Stored as pack.json next to its tiles. */
public final class MapPack {
    public int version = 1;
    public String name;
    public String server = "";
    public String dimension = "minecraft:overworld";
    public int nextId = 1;
    /** True when this pack was received from a host (its zones follow the host's copy). */
    public boolean fromHost;
    public List<Zone> zones = new ArrayList<>();
}
