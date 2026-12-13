package com.hideandseek.map;

import java.util.ArrayList;
import java.util.List;

/** A play area: a polygon on the X/Z plane, optionally limited in height. */
public final class Zone {
    public static final int[] PALETTE = {
            0x4CAF50, 0x2196F3, 0xFF9800, 0xE91E63, 0x9C27B0, 0x00BCD4,
            0xFFEB3B, 0x795548, 0x8BC34A, 0xF44336, 0x3F51B5, 0x009688
    };

    public int id;
    public String name = "Zone";
    public int color = 0x4CAF50;
    public List<int[]> points = new ArrayList<>();
    public Integer yMin;
    public Integer yMax;
    public int[] waypoint; // x, y, z (optional)
    /** Made by Auto layout; pressing it again replaces these, but never areas you drew yourself. */
    public boolean auto;

    public boolean contains(double x, double y, double z) {
        if (points.size() < 3) return false;
        if (yMin != null && y < yMin) return false;
        if (yMax != null && y > yMax + 1) return false;
        return Geometry.contains(points, x, z);
    }

    public double[] center() {
        if (waypoint != null) return new double[]{waypoint[0] + 0.5, waypoint[2] + 0.5};
        return Geometry.centroid(points);
    }

    private transient double[] split;
    private transient int splitHash;

    /** The equal-area cut used by the seek-phase split (see Geometry.halfSplit); cached. */
    public double[] split() {
        int h = 1;
        for (int[] p : points) h = h * 31 + p[0] * 7 + p[1];
        if (split == null || h != splitHash) {
            split = Geometry.halfSplit(points);
            splitHash = h;
        }
        return split;
    }

    /** 1 or 2: which half of the split this position is in. */
    public int halfOf(double x, double z) {
        return Geometry.halfOf(split(), x, z);
    }

    /** "Area 1 (west)" etc. */
    public String halfName(int half) {
        boolean xCut = split()[0] == 0;
        String dir = half == 1 ? (xCut ? "west" : "north") : (xCut ? "east" : "south");
        return "Area " + half + " (" + dir + ")";
    }

    public String label() {
        return "#" + id + " " + name;
    }
}
