package ai.timefold.solver.examples.banquet.common;

import java.util.Arrays;

/**
 * Working time windows on an integer minute axis.
 * <p>
 * A task fits only when its whole [start, start + duration) interval lies inside a single window.
 * The default {@link #ALL_DAY} grid is the identity: every non-negative start fits.
 */
public final class TimeGrid {

    public static final TimeGrid ALL_DAY = new TimeGrid(new int[][] { { 0, Integer.MAX_VALUE } });

    private final int[][] windows;
    private final int[] windowEnds;

    /**
     * @param windows sorted, non-overlapping half-open [start, end) intervals with non-negative starts
     */
    public TimeGrid(int[][] windows) {
        if (windows == null || windows.length == 0) {
            throw new IllegalArgumentException("The windows of a time grid must not be empty.");
        }
        var copy = new int[windows.length][];
        for (var i = 0; i < windows.length; i++) {
            var window = windows[i];
            if (window == null || window.length != 2) {
                throw new IllegalArgumentException("Each window must contain a start and an end minute.");
            }
            var start = window[0];
            var end = window[1];
            if (start < 0 || end <= start) {
                throw new IllegalArgumentException(
                        "The window [%d, %d) must have a non-negative start before its end.".formatted(start, end));
            }
            if (i > 0 && start < copy[i - 1][1]) {
                throw new IllegalArgumentException("The windows must be sorted and non-overlapping.");
            }
            copy[i] = new int[] { start, end };
        }
        this.windows = copy;
        this.windowEnds = new int[copy.length];
        for (var i = 0; i < copy.length; i++) {
            windowEnds[i] = copy[i][1];
        }
    }

    /** @return a defensive copy of the sorted working windows. */
    public int[][] windows() {
        var copy = new int[windows.length][];
        for (var i = 0; i < windows.length; i++) {
            copy[i] = windows[i].clone();
        }
        return copy;
    }

    /** @return true when the full [start, start + duration) interval lies inside one working window. */
    public boolean fits(int start, int duration) {
        if (start < 0 || duration < 0) {
            return false;
        }
        var index = Arrays.binarySearch(windowEnds, start);
        if (index < 0) {
            index = -index - 1;
        }
        while (index < windows.length && windows[index][0] <= start) {
            return (long) start + duration <= windows[index][1];
        }
        return index > 0 && (long) start + duration <= windows[index - 1][1];
    }

    /**
     * @param ready the earliest allowed start minute
     * @param duration the task duration in minutes
     * @return the earliest start minute at or after ready that fits, or -1 when no window can hold the task
     */
    public int nextStart(int ready, int duration) {
        if (duration < 0) {
            throw new IllegalArgumentException("The duration (%d) must not be negative.".formatted(duration));
        }
        var minReady = Math.max(0, ready);
        var requiredEnd = (long) minReady + duration;
        var index = Arrays.binarySearch(windowEnds, (int) Math.min(Integer.MAX_VALUE, requiredEnd));
        if (index < 0) {
            index = -index - 1;
        }
        for (var i = index; i < windows.length; i++) {
            var start = Math.max(minReady, windows[i][0]);
            if ((long) start + duration <= windows[i][1]) {
                return start;
            }
        }
        return -1;
    }

    /**
     * @param start the task start minute
     * @param duration the task duration in minutes
     * @return the number of minutes of [start, start + duration) that fall outside working windows
     */
    public int violationMinutes(int start, int duration) {
        if (start < 0 || duration <= 0) {
            return 0;
        }
        var end = (long) start + duration;
        var inside = 0L;
        for (var window : windows) {
            var overlap = Math.min(end, window[1]) - Math.max((long) start, window[0]);
            if (overlap > 0) {
                inside += overlap;
            }
        }
        return (int) Math.min(Integer.MAX_VALUE, end - start - inside);
    }

    /** @return the latest end minute of all windows, capped at {@link Integer#MAX_VALUE}. */
    public int horizon() {
        return windowEnds[windowEnds.length - 1];
    }
}
