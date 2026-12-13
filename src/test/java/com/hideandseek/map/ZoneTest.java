package com.hideandseek.map;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ZoneTest {
    private static Zone rect(int w, int h) {
        Zone z = new Zone();
        z.points = new java.util.ArrayList<>(List.of(new int[]{0, 0}, new int[]{w, 0}, new int[]{w, h}, new int[]{0, h}));
        return z;
    }

    @Test
    void wideAreaIsSplitWestAndEast() {
        Zone z = rect(100, 20);
        assertEquals(1, z.halfOf(10, 10));
        assertEquals(2, z.halfOf(90, 10));
        assertEquals("Area 1 (west)", z.halfName(1));
        assertEquals("Area 2 (east)", z.halfName(2));
    }

    @Test
    void tallAreaIsSplitNorthAndSouth() {
        Zone z = rect(20, 100);
        assertEquals(1, z.halfOf(10, 10));
        assertEquals(2, z.halfOf(10, 90));
        assertEquals("Area 1 (north)", z.halfName(1));
    }

    @Test
    void heightLimits() {
        Zone z = rect(10, 10);
        z.yMin = 60;
        z.yMax = 70;
        assertTrue(z.contains(5, 65, 5));
        assertFalse(z.contains(5, 50, 5));
        assertTrue(z.contains(5, 70.9, 5), "standing on the top block still counts");
        assertFalse(z.contains(5, 72, 5));
    }

    @Test
    void splitIsCachedButFollowsEdits() {
        Zone z = rect(100, 20);
        double[] a = z.split();
        assertSame(a, z.split());
        z.points.set(1, new int[]{200, 0});
        z.points.set(2, new int[]{200, 20});
        assertNotSame(a, z.split());
    }
}
