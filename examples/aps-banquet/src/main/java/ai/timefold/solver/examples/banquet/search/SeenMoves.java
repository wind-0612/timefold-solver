package ai.timefold.solver.examples.banquet.search;

/** HashSet-like marker for candidate moves that were already evaluated in the current iteration. */
final class SeenMoves {

    private final long[] keys;
    private final int[] stamps;

    SeenMoves(int taskCount) {
        var seenSize = 16;
        while (seenSize < 4 * taskCount) {
            seenSize <<= 1;
        }
        this.keys = new long[seenSize];
        this.stamps = new int[seenSize];
    }

    /**
     * Marks a move key for the given iteration.
     *
     * @param key the move key
     * @param stamp the iteration number
     * @return true when the move was not seen in this iteration
     */
    boolean mark(long key, int stamp) {
        var mask = keys.length - 1;
        var slot = (int) (key ^ (key >>> 32)) & mask;
        while (stamps[slot] == stamp) {
            if (keys[slot] == key) {
                return false;
            }
            slot = (slot + 1) & mask;
        }
        stamps[slot] = stamp;
        keys[slot] = key;
        return true;
    }
}
