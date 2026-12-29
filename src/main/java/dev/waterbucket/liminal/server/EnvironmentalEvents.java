package dev.waterbucket.liminal.server;

import java.util.List;
import java.util.SplittableRandom;
import java.util.function.Supplier;

/** One clock per occupied region. Elapsed time is measured in active seconds. */
final class EnvironmentalEvents<T> {
    private final SplittableRandom random;
    private int remaining;
    private T previous;

    EnvironmentalEvents(long seed) {
        random = new SplittableRandom(seed);
        remaining = random.nextInt(55, 146);
    }

    T sample(Supplier<List<T>> eligible) {
        if (--remaining > 0) return null;
        remaining = random.nextInt(35, 90);
        if (random.nextInt(4) == 0) return null;
        var choices = eligible.get().stream().filter(event -> !event.equals(previous)).toList();
        if (choices.isEmpty()) {
            previous = null;
            return null;
        }
        remaining = random.nextInt(85, 245);
        previous = choices.get(random.nextInt(choices.size()));
        return previous;
    }
}
