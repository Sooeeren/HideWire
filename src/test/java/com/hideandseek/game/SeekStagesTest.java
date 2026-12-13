package com.hideandseek.game;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class SeekStagesTest {
    @Test
    void planKeepsTheHostsOrder() {
        Settings c = new Settings();
        c.events = new ArrayList<>(List.of(SeekStages.NO_SNEAK, SeekStages.SPLIT, SeekStages.SPLIT));
        assertEquals(List.of(SeekStages.NO_SNEAK, SeekStages.SPLIT), SeekStages.plan(c, new Random(1)), "no duplicates");
        c.seekStages = false;
        assertTrue(SeekStages.plan(c, new Random(1)).isEmpty());
    }

    @Test
    void randomPickTakesSomeOfTheEnabledEvents() {
        Settings c = new Settings();
        c.events = new ArrayList<>(List.of(1, 2, 3, 4, 5, 6));
        c.randomEvents = true;
        c.eventCount = 3;
        List<Integer> p = SeekStages.plan(c, new Random(7));
        assertEquals(3, p.size());
        assertTrue(c.events.containsAll(p));
    }

    @Test
    void stagesFollowTheClock() {
        GameState st = new GameState();
        st.phase = Phase.SEEK;
        st.phaseStart = 1000;
        st.stageMs = 100;
        st.events = new ArrayList<>(List.of(SeekStages.SPLIT, SeekStages.NO_SNEAK));
        assertEquals(0, SeekStages.stageAt(st, 1050));
        assertEquals(1, SeekStages.stageAt(st, 1150));
        assertEquals(2, SeekStages.stageAt(st, 99999), "never past the last event");
        st.seekStage = 1;
        assertTrue(SeekStages.active(st, SeekStages.SPLIT));
        assertFalse(SeekStages.active(st, SeekStages.NO_SNEAK));
        assertFalse(SeekStages.active(st, SeekStages.BOUNTY), "not in this round's list");
        st.phase = Phase.REVEAL;
        assertFalse(SeekStages.active(st, SeekStages.SPLIT), "effects end with the seek phase");
    }
}
