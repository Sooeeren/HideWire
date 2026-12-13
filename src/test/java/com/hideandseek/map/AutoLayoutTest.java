package com.hideandseek.map;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AutoLayoutTest {
    private static int[] box(Zone z) {
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (int[] p : z.points) {
            b[0] = Math.min(b[0], p[0]);
            b[1] = Math.min(b[1], p[1]);
            b[2] = Math.max(b[2], p[0]);
            b[3] = Math.max(b[3], p[1]);
        }
        return b;
    }

    @Test
    void makesTheRightNumberOfValidAreasThatNeverOverlap() {
        for (long seed = 1; seed <= 30; seed++) {
            List<Zone> zones = AutoLayout.generate(100, -200, 9, 80, seed, null, null);
            assertEquals(9, zones.size());
            for (Zone z : zones) {
                assertTrue(z.points.size() >= 4);
                assertTrue(Math.abs(Geometry.signedArea(z.points)) > 80 * 80 * 0.2, "big enough to play in");
                assertTrue(z.auto);
                assertTrue(z.name.startsWith("Area "));
            }
            for (int i = 0; i < zones.size(); i++) {
                for (int j = i + 1; j < zones.size(); j++) {
                    int[] a = box(zones.get(i)), b = box(zones.get(j));
                    boolean apart = a[2] < b[0] || b[2] < a[0] || a[3] < b[1] || b[3] < a[1];
                    assertTrue(apart, "areas " + i + " and " + j + " overlap (seed " + seed + ")");
                }
            }
        }
    }

    @Test
    void keepsClearOfAreasYouDrew() {
        Zone mine = new Zone();
        mine.points = new java.util.ArrayList<>(List.of(new int[]{-50, -50}, new int[]{50, -50}, new int[]{50, 50}, new int[]{-50, 50}));
        for (long seed = 1; seed <= 10; seed++) {
            for (Zone z : AutoLayout.generate(0, 0, 8, 60, seed, null, null, List.of(mine))) {
                int[] b = box(z);
                boolean apart = b[2] < -50 || b[0] > 50 || b[3] < -50 || b[1] > 50;
                assertTrue(apart, "an auto area lands on the drawn one (seed " + seed + ")");
            }
        }
    }

    @Test
    void theFirstAreaIsWhereYouStand() {
        Zone first = AutoLayout.generate(500, 500, 4, 60, 7, null, null).get(0);
        assertTrue(Geometry.contains(first.points, 500, 500));
    }

    @Test
    void skipsUnusableSpotsAndUsesNames() {
        // pretend everything west of x=0 is ocean
        List<Zone> zones = AutoLayout.generate(0, 0, 6, 60, 3, c -> c[0] >= 0, c -> "Plains");
        assertEquals(6, zones.size());
        for (Zone z : zones) {
            // cells are checked at their middle; an area on the x=0 column may lean a few blocks west
            assertTrue(Geometry.centroid(z.points)[0] > -20, "nothing in the ocean");
            assertEquals("Plains", z.name);
        }
    }
}
