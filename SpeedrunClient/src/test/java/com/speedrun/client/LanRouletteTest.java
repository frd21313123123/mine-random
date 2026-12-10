package com.speedrun.client;

import com.speedrun.shared.Roulette;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class LanRouletteTest {
    @Test
    void slowsToTheServerGoalThenHoldsIt() {
        var pool = List.of("paper", "diamond", "brick", "book");
        var roll = new Roulette<>(pool, "diamond", new Random(7));
        int ticksToReveal = 0;
        var durations = new ArrayList<Integer>();
        while (!roll.revealed() && ticksToReveal < 200) {
            List<String> old = roll.cards();
            assertEquals(5, old.size());
            assertTrue(pool.containsAll(old));
            durations.add(roll.frameMillis());
            assertFalse(roll.tick());
            ticksToReveal++;
            if (!roll.cards().equals(old)) assertEquals(old.subList(1, 5), roll.cards().subList(0, 4));
        }
        assertTrue(roll.revealed());
        assertTrue(ticksToReveal > 50 && ticksToReveal < 120);
        assertEquals("diamond", roll.center());
        assertTrue(durations.getLast() > durations.getFirst());
        for (int i = 0; i < 21; i++) assertFalse(roll.tick());
        assertTrue(roll.tick());
    }

    @Test
    void randomnessCannotChangeThePredeterminedWinner() {
        for (int seed = 0; seed < 100; seed++) {
            var roll = new Roulette<>(List.of("paper", "diamond"), "diamond", new Random(seed));
            for (int tick = 0; tick < 150 && !roll.revealed(); tick++) roll.tick();
            assertTrue(roll.revealed());
            assertEquals("diamond", roll.center());
        }
    }
}
