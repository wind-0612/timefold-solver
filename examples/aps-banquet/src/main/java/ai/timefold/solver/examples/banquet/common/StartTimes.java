package ai.timefold.solver.examples.banquet.common;

import java.util.List;
import java.util.stream.IntStream;

/** Shared planning value ranges. */
public final class StartTimes {

    private StartTimes() {
    }

    /**
     * @param maximum the inclusive upper bound in minutes
     * @return all candidate start minutes from zero to the maximum
     */
    public static List<Integer> upTo(int maximum) {
        return IntStream.rangeClosed(0, maximum).boxed().toList();
    }
}
