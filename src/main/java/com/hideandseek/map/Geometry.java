package com.hideandseek.map;

import java.util.ArrayList;
import java.util.List;

public final class Geometry {
    private Geometry() { }

    /** Ray-casting point-in-polygon test. */
    public static boolean contains(List<int[]> pts, double x, double z) {
        boolean in = false;
        int n = pts.size();
        for (int i = 0, j = n - 1; i < n; j = i++) {
            double xi = pts.get(i)[0], zi = pts.get(i)[1];
            double xj = pts.get(j)[0], zj = pts.get(j)[1];
            if ((zi > z) != (zj > z) && x < (xj - xi) * (z - zi) / (zj - zi) + xi) in = !in;
        }
        return in;
    }

    /** @return {nearestX, nearestZ, distance, segmentIndex} for the closest point on the polygon outline. */
    public static double[] nearestOnEdge(List<int[]> pts, double x, double z) {
        double best = Double.MAX_VALUE, bx = x, bz = z;
        int seg = -1, n = pts.size();
        for (int i = 0; i < n; i++) {
            int[] a = pts.get(i), b = pts.get((i + 1) % n);
            double dx = b[0] - a[0], dz = b[1] - a[1];
            double len2 = dx * dx + dz * dz;
            double t = len2 == 0 ? 0 : ((x - a[0]) * dx + (z - a[1]) * dz) / len2;
            t = Math.max(0, Math.min(1, t));
            double px = a[0] + t * dx, pz = a[1] + t * dz;
            double d = Math.hypot(x - px, z - pz);
            if (d < best) {
                best = d;
                bx = px;
                bz = pz;
                seg = i;
            }
        }
        return new double[]{bx, bz, best, seg};
    }

    /** A random point inside the polygon, at least {@code margin} blocks from its edge if possible. */
    public static double[] randomInside(List<int[]> pts, java.util.Random rnd, double margin) {
        if (pts.size() < 3) return centroid(pts);
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (int[] p : pts) {
            minX = Math.min(minX, p[0]);
            maxX = Math.max(maxX, p[0]);
            minZ = Math.min(minZ, p[1]);
            maxZ = Math.max(maxZ, p[1]);
        }
        double[] fallback = null;
        for (int i = 0; i < 400; i++) {
            double x = minX + rnd.nextDouble() * (maxX - minX), z = minZ + rnd.nextDouble() * (maxZ - minZ);
            if (!contains(pts, x, z)) continue;
            if (nearestOnEdge(pts, x, z)[2] >= margin) return new double[]{x, z};
            if (fallback == null) fallback = new double[]{x, z};
        }
        return fallback != null ? fallback : centroid(pts);
    }

    public static double[] centroid(List<int[]> pts) {
        if (pts.isEmpty()) return new double[]{0, 0};
        double a = signedArea(pts);
        if (Math.abs(a) < 1e-6) {
            double sx = 0, sz = 0;
            for (int[] p : pts) {
                sx += p[0];
                sz += p[1];
            }
            return new double[]{sx / pts.size(), sz / pts.size()};
        }
        double cx = 0, cz = 0;
        int n = pts.size();
        for (int i = 0; i < n; i++) {
            int[] p = pts.get(i), q = pts.get((i + 1) % n);
            double f = (double) p[0] * q[1] - (double) q[0] * p[1];
            cx += (p[0] + q[0]) * f;
            cz += (p[1] + q[1]) * f;
        }
        return new double[]{cx / (6 * a), cz / (6 * a)};
    }

    public static double signedArea(List<int[]> pts) {
        double s = 0;
        int n = pts.size();
        for (int i = 0; i < n; i++) {
            int[] p = pts.get(i), q = pts.get((i + 1) % n);
            s += (double) p[0] * q[1] - (double) q[0] * p[1];
        }
        return s / 2;
    }

    // ------------------------------------------------------------------ splitting an area in two halves

    /**
     * A straight cut across the longer side of the polygon that leaves equal area on both sides.
     * @return {axis (0 = cut at an X value, 1 = cut at a Z value), value}. Half 1 is the smaller-coordinate side.
     */
    public static double[] halfSplit(List<int[]> pts) {
        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE, minZ = Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
        for (int[] p : pts) {
            minX = Math.min(minX, p[0]);
            maxX = Math.max(maxX, p[0]);
            minZ = Math.min(minZ, p[1]);
            maxZ = Math.max(maxZ, p[1]);
        }
        int axis = (maxX - minX) >= (maxZ - minZ) ? 0 : 1;
        double lo = axis == 0 ? minX : minZ, hi = axis == 0 ? maxX : maxZ;
        double total = Math.abs(signedArea(pts));
        for (int i = 0; i < 40; i++) {
            double mid = (lo + hi) / 2;
            if (Math.abs(areaD(clipHalf(pts, axis, mid, 1))) < total / 2) lo = mid;
            else hi = mid;
        }
        return new double[]{axis, (lo + hi) / 2};
    }

    /** Which half (1 or 2) a point is in, for a split from {@link #halfSplit}. */
    public static int halfOf(double[] split, double x, double z) {
        return (split[0] == 0 ? x : z) < split[1] ? 1 : 2;
    }

    /** The part of the polygon on one side of the cut (side 1 = below the value), as double points. */
    public static List<double[]> clipHalf(List<int[]> pts, int axis, double v, int side) {
        List<double[]> out = new ArrayList<>();
        int n = pts.size();
        for (int i = 0; i < n; i++) {
            int[] a = pts.get(i), b = pts.get((i + 1) % n);
            double ca = axis == 0 ? a[0] : a[1], cb = axis == 0 ? b[0] : b[1];
            boolean ina = side == 1 ? ca < v : ca >= v, inb = side == 1 ? cb < v : cb >= v;
            if (ina) out.add(new double[]{a[0], a[1]});
            if (ina != inb) {
                double t = (v - ca) / (cb - ca);
                out.add(new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t});
            }
        }
        return out;
    }

    public static double areaD(List<double[]> pts) {
        double s = 0;
        int n = pts.size();
        for (int i = 0; i < n; i++) {
            double[] p = pts.get(i), q = pts.get((i + 1) % n);
            s += p[0] * q[1] - q[0] * p[1];
        }
        return s / 2;
    }

    public static double[] centroidD(List<double[]> pts) {
        double a = areaD(pts), cx = 0, cz = 0;
        int n = pts.size();
        if (n == 0) return new double[]{0, 0};
        if (Math.abs(a) < 1e-6) {
            for (double[] p : pts) {
                cx += p[0];
                cz += p[1];
            }
            return new double[]{cx / n, cz / n};
        }
        for (int i = 0; i < n; i++) {
            double[] p = pts.get(i), q = pts.get((i + 1) % n);
            double f = p[0] * q[1] - q[0] * p[1];
            cx += (p[0] + q[0]) * f;
            cz += (p[1] + q[1]) * f;
        }
        return new double[]{cx / (6 * a), cz / (6 * a)};
    }

    /**
     * The pieces of the cut line that lie inside the polygon, as {x1, z1, x2, z2} segments
     * (a concave area can be crossed more than once).
     */
    public static List<double[]> cutSegments(List<int[]> pts, double[] split) {
        int axis = (int) split[0];
        double v = split[1];
        List<Double> hits = new ArrayList<>();
        int n = pts.size();
        for (int i = 0; i < n; i++) {
            int[] a = pts.get(i), b = pts.get((i + 1) % n);
            double ca = axis == 0 ? a[0] : a[1], cb = axis == 0 ? b[0] : b[1];
            if ((ca < v) == (cb < v)) continue;
            double t = (v - ca) / (cb - ca);
            hits.add(axis == 0 ? a[1] + (b[1] - a[1]) * t : a[0] + (b[0] - a[0]) * t);
        }
        hits.sort(Double::compare);
        List<double[]> out = new ArrayList<>();
        for (int i = 0; i + 1 < hits.size(); i += 2) {
            double o1 = hits.get(i), o2 = hits.get(i + 1);
            out.add(axis == 0 ? new double[]{v, o1, v, o2} : new double[]{o1, v, o2, v});
        }
        return out;
    }

    private static double cross(int[] a, int[] b, int[] c) {
        return (double) (b[0] - a[0]) * (c[1] - a[1]) - (double) (b[1] - a[1]) * (c[0] - a[0]);
    }

    private static boolean inTriangle(int[] p, int[] a, int[] b, int[] c) {
        double d1 = cross(a, b, p), d2 = cross(b, c, p), d3 = cross(c, a, p);
        boolean neg = d1 < 0 || d2 < 0 || d3 < 0;
        boolean pos = d1 > 0 || d2 > 0 || d3 > 0;
        return !(neg && pos);
    }

    /** Ear-clipping triangulation; works for concave (non self-intersecting) polygons. */
    public static List<int[]> triangulate(List<int[]> p) {
        List<int[]> out = new ArrayList<>();
        int n = p.size();
        if (n < 3) return out;
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < n; i++) idx.add(i);
        boolean ccw = signedArea(p) > 0;
        int guard = 0;
        while (idx.size() > 3 && guard++ < 5000) {
            boolean clipped = false;
            for (int i = 0; i < idx.size(); i++) {
                int a = idx.get((i + idx.size() - 1) % idx.size()), b = idx.get(i), c = idx.get((i + 1) % idx.size());
                double cr = cross(p.get(a), p.get(b), p.get(c));
                if (ccw ? cr <= 0 : cr >= 0) continue;
                boolean blocked = false;
                for (int k : idx) {
                    if (k == a || k == b || k == c) continue;
                    if (inTriangle(p.get(k), p.get(a), p.get(b), p.get(c))) {
                        blocked = true;
                        break;
                    }
                }
                if (blocked) continue;
                out.add(new int[]{a, b, c});
                idx.remove(i);
                clipped = true;
                break;
            }
            if (!clipped) break;
        }
        // fallback: fan whatever is left
        for (int i = 1; i + 1 < idx.size(); i++) out.add(new int[]{idx.get(0), idx.get(i), idx.get(i + 1)});
        return out;
    }
}
