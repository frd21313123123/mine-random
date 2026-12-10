package com.speedrun.shared;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.random.RandomGenerator;

/** The server chooses the winner once; the rest of the strip is presentation only. */
public final class Roulette<T> {
    private static final int[] STEP_TICKS = {2, 2, 2, 2, 2, 2, 2, 2, 2, 3, 3, 3, 3, 4, 4, 5, 6, 8, 10, 12};
    private static final int REVEAL_TICKS = 22;
    private static final int WIDTH = 5;
    private final List<T> strip;
    private int index;
    private int tickInFrame;

    public Roulette(List<T> pool, T winner, RandomGenerator random) {
        var entries = new ArrayList<T>();
        int winningIndex = STEP_TICKS.length + WIDTH / 2;
        for (int i = 0; i < STEP_TICKS.length + WIDTH; i++) {
            boolean nextToWinner = Math.abs(i - winningIndex) == 1;
            T previous = entries.isEmpty() ? null : entries.getLast();
            // The final center is always the real goal, never picked by the animation.
            if (i == winningIndex) {
                entries.add(winner);
            } else {
                var alternatives = pool.stream().filter(item -> !Objects.equals(item, previous))
                        .filter(item -> !nextToWinner || !Objects.equals(item, winner)).toList();
                entries.add(alternatives.isEmpty() ? winner : alternatives.get(random.nextInt(alternatives.size())));
            }
        }
        strip = List.copyOf(entries);
    }

    public boolean revealed() { return index == STEP_TICKS.length; }
    public T center() { return strip.get(index + WIDTH / 2); }
    public List<T> cards() { return strip.subList(index, index + WIDTH); }
    public int frameMillis() { return revealed() ? 0 : STEP_TICKS[index] * 50; }

    /** Returns true only after the winning frame has been held on screen. */
    public boolean tick() {
        int duration = revealed() ? REVEAL_TICKS : STEP_TICKS[index];
        if (++tickInFrame < duration) return false;
        if (revealed()) return true;
        index++;
        tickInFrame = 0;
        return false;
    }
}
