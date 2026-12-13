package com.hideandseek.map;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class GeometryTest {
    private static final List<int[]> SQUARE = List.of(new int[]{0, 0}, new int[]{10, 0}, new int[]{10, 10}, new int[]{0, 10});
    /** An L shape: a 20x10 bar with a 10x10 block on top of its left half. */
    private static final List<int[]> L = List.of(new int[]{0, 0}, new int[]{20, 0}, new int[]{20, 10}, new int[]{10, 10},
            new int[]{10, 20}, new int[]{0, 20});

    @Test
    void containsInsideAndOutside() {
        assertTrue(Geometry.contains(SQUARE, 5, 5));
        assertFalse(Geometry.contains(SQUARE, 15, 5));
        assertFalse(Geometry.contains(SQUARE, -0.5, 5));
        assertTrue(Geometry.contains(L, 5, 15));
        assertFalse(Geometry.contains(L, 15, 15), "the missing corner of the L");
    }

    @Test
    void nearestOnEdge() {
        double[] n = Geometry.nearestOnEdge(SQUARE, 5, 2);
        assertEquals(5, n[0], 1e-9);
        assertEquals(0, n[1], 1e-9);
        assertEquals(2, n[2], 1e-9);
        assertEquals(0, (int) n[3], "the first segment, (0,0)-(10,0)");
    }

    @Test
    void halfSplitCutsTheAreaInTwoEqualParts() {
        for (List<int[]> poly : List.of(SQUARE, L)) {
            double[] split = Geometry.halfSplit(poly);
            int axis = (int) split[0];
            double a1 = Math.abs(Geometry.areaD(Geometry.clipHalf(poly, axis, split[1], 1)));
            double a2 = Math.abs(Geometry.areaD(Geometry.clipHalf(poly, axis, split[1], 2)));
            assertEquals(Math.abs(Geometry.signedArea(poly)), a1 + a2, 1e-6);
            assertEquals(a1, a2, Math.abs(Geometry.signedArea(poly)) * 0.01, "both halves have the same area");
        }
    }

    @Test
    void randomInsideStaysInside() {
        Random rnd = new Random(42);
        for (int i = 0; i < 200; i++) {
            double[] p = Geometry.randomInside(L, rnd, 1);
            assertTrue(Geometry.contains(L, p[0], p[1]));
            assertTrue(Geometry.nearestOnEdge(L, p[0], p[1])[2] >= 1 - 1e-9, "at least the margin from the edge");
        }
    }
}
