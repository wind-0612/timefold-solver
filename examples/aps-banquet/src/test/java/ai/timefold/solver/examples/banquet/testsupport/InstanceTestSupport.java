package ai.timefold.solver.examples.banquet.testsupport;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import ai.timefold.solver.examples.banquet.domain.DependencyAnchor;
import ai.timefold.solver.examples.banquet.domain.ProductionResource;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;

/** Builds dense task and resource indices and dependency edges of a planning solution for tests. */
public final class InstanceTestSupport {

    private InstanceTestSupport() {
    }

    /**
     * @param lowFrom the lower-bound edge source tasks
     * @param lowTo the lower-bound edge target tasks
     * @param lowOffset the lower-bound edge weights
     * @param upFrom the upper-bound edge source tasks
     * @param upTo the upper-bound edge target tasks
     * @param upCap the upper-bound edge weights
     */
    public record Edges(List<Integer> lowFrom, List<Integer> lowTo, List<Integer> lowOffset,
            List<Integer> upFrom, List<Integer> upTo, List<Integer> upCap) {
    }

    /**
     * @param solution the planning problem
     * @return the duration per task in task list order
     */
    public static int[] durations(ProductionSchedule solution) {
        var tasks = solution.getTaskList();
        var durations = new int[tasks.size()];
        for (var i = 0; i < tasks.size(); i++) {
            durations[i] = tasks.get(i).getDurationMinutes();
        }
        return durations;
    }

    /**
     * @param solution the planning problem
     * @return the dense resource index per task in task list order
     */
    public static int[] resources(ProductionSchedule solution) {
        var tasks = solution.getTaskList();
        var resourceById = new HashMap<ProductionResource, Integer>();
        var resources = new int[tasks.size()];
        for (var i = 0; i < tasks.size(); i++) {
            resources[i] = resourceById.computeIfAbsent(tasks.get(i).getResource(), ignored -> resourceById.size());
        }
        return resources;
    }

    /**
     * @param resources the dense resource index per task
     * @return the number of distinct resources
     */
    public static int resourceCount(int[] resources) {
        var resourceCount = 0;
        for (var resource : resources) {
            resourceCount = Math.max(resourceCount, resource + 1);
        }
        return resourceCount;
    }

    /**
     * @param solution the planning problem
     * @param durations the duration per task
     * @return the dependency edges between task indices
     */
    public static Edges edges(ProductionSchedule solution, int[] durations) {
        var tasks = solution.getTaskList();
        var indexById = new HashMap<String, Integer>();
        for (var i = 0; i < tasks.size(); i++) {
            indexById.put(tasks.get(i).getId(), i);
        }
        var lowFrom = new ArrayList<Integer>();
        var lowTo = new ArrayList<Integer>();
        var lowOffset = new ArrayList<Integer>();
        var upFrom = new ArrayList<Integer>();
        var upTo = new ArrayList<Integer>();
        var upCap = new ArrayList<Integer>();
        for (var dependency : solution.getDependencyList()) {
            var from = indexById.get(dependency.predecessorId());
            var to = indexById.get(dependency.successorId());
            var anchorOffset = dependency.predecessorAnchor() == DependencyAnchor.END ? durations[from] : 0;
            lowFrom.add(from);
            lowTo.add(to);
            lowOffset.add(anchorOffset + dependency.minimumDelay());
            if (dependency.maximumDelay() != Integer.MAX_VALUE) {
                upFrom.add(from);
                upTo.add(to);
                upCap.add(anchorOffset + dependency.maximumDelay());
            }
        }
        return new Edges(lowFrom, lowTo, lowOffset, upFrom, upTo, upCap);
    }
}
