package ai.timefold.solver.examples.banquet.common;

import java.util.ArrayList;
import java.util.List;

/** Shared operations on resource task orders. */
public final class ResourceOrders {

    private ResourceOrders() {
    }

    /**
     * @param orders the task orders per resource
     * @return a deep copy of the orders
     */
    public static List<List<Integer>> copy(List<List<Integer>> orders) {
        var copy = new ArrayList<List<Integer>>(orders.size());
        for (var order : orders) {
            copy.add(new ArrayList<>(order));
        }
        return copy;
    }

    /**
     * Swaps two positions of an order.
     *
     * @param order the task order
     * @param i the first position
     * @param j the second position
     */
    public static void swap(List<Integer> order, int i, int j) {
        var temp = order.get(i);
        order.set(i, order.get(j));
        order.set(j, temp);
    }
}
