package ai.timefold.solver.examples.banquet.domain;

import java.util.Arrays;

import ai.timefold.solver.examples.banquet.common.TimeGrid;

/** Working windows of one exclusive resource, such as a shift pattern and maintenance windows. */
public final class ResourceCalendar {

    private final ProductionResource resource;
    private final int[][] windows;
    private final TimeGrid timeGrid;

    /**
     * @param resource the resource that owns this calendar
     * @param windows sorted, non-overlapping half-open [start, end) working windows
     */
    public ResourceCalendar(ProductionResource resource, int[][] windows) {
        if (resource == null) {
            throw new IllegalArgumentException("The resource of a calendar must not be null.");
        }
        var copy = new int[windows == null ? 0 : windows.length][];
        for (var i = 0; i < copy.length; i++) {
            copy[i] = windows[i] == null ? null : windows[i].clone();
        }
        this.resource = resource;
        this.windows = copy;
        this.timeGrid = new TimeGrid(copy);
    }

    /** @return the resource that owns this calendar. */
    public ProductionResource resource() {
        return resource;
    }

    /** @return a defensive copy of the working windows. */
    public int[][] windows() {
        var copy = new int[windows.length][];
        for (var i = 0; i < windows.length; i++) {
            copy[i] = windows[i].clone();
        }
        return copy;
    }

    /** @return the time grid of this calendar. */
    public TimeGrid timeGrid() {
        return timeGrid;
    }

    /** @return the minutes of [start, start + duration) outside this calendar. */
    public int violationMinutes(int start, int duration) {
        return timeGrid.violationMinutes(start, duration);
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof ResourceCalendar calendar)) {
            return false;
        }
        return resource.equals(calendar.resource) && Arrays.deepEquals(windows, calendar.windows);
    }

    @Override
    public int hashCode() {
        return 31 * resource.hashCode() + Arrays.deepHashCode(windows);
    }

    @Override
    public String toString() {
        return resource + "-calendar";
    }
}
