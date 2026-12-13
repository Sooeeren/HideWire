package com.hideandseek.map;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Auto layout: fills the space around a point with play areas of mixed shapes (rectangles, circles, L-shapes,
 * hexagons) that never overlap. Pure geometry; the map editor passes in what it knows about the world.
 */
public final class AutoLayout {
    private AutoLayout() { }

    /**
     * @param cx,cz   where to start (the player's position)
     * @param count   how many areas
     * @param size    roughly how wide each area is, in blocks
     * @param usable  given a cell center {x, z}: may an area go here? (e.g. not in the ocean)
     * @param namer   given a cell center {x, z}: a name for the area, or null for "Area N"
     */
    public static List<Zone> generate(int cx, int cz, int count, int size, long seed,
                                      Predicate<int[]> usable, Function<int[], String> namer) {
        return generate(cx, cz, count, size, seed, usable, namer, List.of());
    }

    /** As above, keeping clear of areas that are already there (the ones you drew yourself). */
    public static List<Zone> generate(int cx, int cz, int count, int size, long seed,
                                      Predicate<int[]> usable, Function<int[], String> namer, List<Zone> avoid) {
        Random rnd = new Random(seed);
        int pitch = (int) Math.round(size * 1.25); // a gap of at least a quarter area between neighbours
        // grid cells sorted from the middle outwards, so the areas cluster around the start point
        List<int[]> cells = new ArrayList<>();
        int ring = (int) Math.ceil(Math.sqrt(count)) + 3;
        for (int gx = -ring; gx <= ring; gx++) for (int gz = -ring; gz <= ring; gz++) cells.add(new int[]{gx, gz});
        cells.sort(Comparator.comparingDouble((int[] c) -> Math.hypot(c[0], c[1])).thenComparingInt(c -> c[0] * 31 + c[1]));

        List<Zone> out = new ArrayList<>();
        for (int[] cell : cells) {
            if (out.size() >= count) break;
            int mx = cx + cell[0] * pitch, mz = cz + cell[1] * pitch;
            if (usable != null && !usable.test(new int[]{mx, mz})) continue;
            if (hits(avoid, mx - size / 2 - 4, mz - size / 2 - 4, mx + size / 2 + 4, mz + size / 2 + 4)) continue;
            double s = size * (0.75 + rnd.nextDouble() * 0.25); // 75-100% of the size
            double slack = (size - s) / 2; // move it around inside its cell without touching the neighbours
            double ox = mx + (rnd.nextDouble() * 2 - 1) * slack, oz = mz + (rnd.nextDouble() * 2 - 1) * slack;
            Zone z = new Zone();
            z.points = shape(out.size() % 4 == 0 ? rnd.nextInt(4) : (out.size() + rnd.nextInt(3)) % 4, ox, oz, s, rnd);
            z.color = Zone.PALETTE[out.size() % Zone.PALETTE.length];
            String name = namer == null ? null : namer.apply(new int[]{mx, mz});
            z.name = name == null || name.isBlank() ? "Area " + (out.size() + 1) : name;
            z.auto = true;
            out.add(z);
        }
        return out;
    }

    /** One area shape inside a square of side s around (x, z). */
    static List<int[]> shape(int kind, double x, double z, double s, Random rnd) {
        List<int[]> p = new ArrayList<>();
        double h = s / 2;
        switch (kind) {
            case 0 -> { // rectangle, not always square
                double w = h * (0.7 + rnd.nextDouble() * 0.3), d = h * (0.7 + rnd.nextDouble() * 0.3);
                add(p, x - w, z - d);
                add(p, x + w, z - d);
                add(p, x + w, z + d);
                add(p, x - w, z + d);
            }
            case 1 -> { // circle
                for (int i = 0; i < 20; i++) {
                    double a = Math.PI * 2 * i / 20;
                    add(p, x + Math.cos(a) * h, z + Math.sin(a) * h);
                }
            }
            case 2 -> { // L-shape: the square without one corner
                int corner = rnd.nextInt(4);
                double[][] sq = {{x - h, z - h}, {x + h, z - h}, {x + h, z + h}, {x - h, z + h}};
                for (int i = 0; i < 4; i++) {
                    if (i == corner) { // cut a quarter out here
                        double[] prev = sq[(i + 3) % 4], c = sq[i], next = sq[(i + 1) % 4];
                        add(p, (prev[0] + c[0]) / 2, (prev[1] + c[1]) / 2);
                        add(p, x, z);
                        add(p, (next[0] + c[0]) / 2, (next[1] + c[1]) / 2);
                    } else {
                        add(p, sq[i][0], sq[i][1]);
                    }
                }
            }
            default -> { // hexagon
                double turn = rnd.nextDouble() * Math.PI / 3;
                for (int i = 0; i < 6; i++) {
                    double a = turn + Math.PI * 2 * i / 6;
                    add(p, x + Math.cos(a) * h, z + Math.sin(a) * h);
                }
            }
        }
        return p;
    }

    /** Does any of these areas reach into the box? (bounding boxes: a little cautious, never overlapping) */
    private static boolean hits(List<Zone> zones, int x0, int z0, int x1, int z1) {
        for (Zone z : zones) {
            if (z.points.isEmpty()) continue;
            int ax0 = Integer.MAX_VALUE, az0 = Integer.MAX_VALUE, ax1 = Integer.MIN_VALUE, az1 = Integer.MIN_VALUE;
            for (int[] p : z.points) {
                ax0 = Math.min(ax0, p[0]);
                az0 = Math.min(az0, p[1]);
                ax1 = Math.max(ax1, p[0]);
                az1 = Math.max(az1, p[1]);
            }
            if (ax0 <= x1 && x0 <= ax1 && az0 <= z1 && z0 <= az1) return true;
        }
        return false;
    }

    private static void add(List<int[]> p, double x, double z) {
        p.add(new int[]{(int) Math.round(x), (int) Math.round(z)});
    }
}
