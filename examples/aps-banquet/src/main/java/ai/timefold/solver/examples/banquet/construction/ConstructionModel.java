package ai.timefold.solver.examples.banquet.construction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;

import ai.timefold.solver.examples.banquet.common.TimeGrid;
import ai.timefold.solver.examples.banquet.domain.DependencyAnchor;
import ai.timefold.solver.examples.banquet.domain.ProductionOrder;
import ai.timefold.solver.examples.banquet.domain.ProductionResource;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;

/**
 * Indexed view of a planning solution for the construction heuristics.
 * <p>
 * It maps tasks and resources to dense integer indices and turns dependencies into timing edges.
 */
final class ConstructionModel {

    private static final List<ProductionResource> STANDARD_RESOURCES = List.of(ProductionResource.PREPARATION,
            ProductionResource.FRYER, ProductionResource.STEAMER, ProductionResource.WOK);

    final int taskCount;
    final int resourceCount;
    final int maxStart;
    final int[] durations;
    final int[] resources;
    final int[][] candidateResources;
    final int[][] candidateDurations;
    final boolean flexibleRouting;
    final List<Integer> lowFrom = new ArrayList<>();
    final List<Integer> lowTo = new ArrayList<>();
    final List<Integer> lowOffset = new ArrayList<>();
    final List<Integer> dependencyBaseOffset = new ArrayList<>();
    final boolean[] dependencyFollowsDuration;
    final List<Integer> upFrom = new ArrayList<>();
    final List<Integer> upTo = new ArrayList<>();
    final List<Integer> upCap = new ArrayList<>();
    final int[] predecessorCount;
    final List<List<Integer>> successors = new ArrayList<>();
    private final List<ProductionResource> resourceByIndex;
    final TimeGrid[] timeGrids;
    final int orderCount;
    final int[] orderOfTask;
    final int[] dueMinutes;
    final int[] orderWeights;
    final List<List<Integer>> jobChains;

    private ConstructionModel(ProductionSchedule solution) {
        var tasks = solution.getTaskList();
        taskCount = tasks.size();
        maxStart = solution.getStartMinuteList().getLast();
        var resourceById = new LinkedHashMap<ProductionResource, Integer>();
        for (var standard : STANDARD_RESOURCES) {
            resourceById.put(standard, resourceById.size());
        }
        for (var task : tasks) {
            for (var candidate : task.getCandidateResources()) {
                if (!resourceById.containsKey(candidate)) {
                    resourceById.put(candidate, resourceById.size());
                }
            }
        }
        durations = new int[taskCount];
        resources = new int[taskCount];
        candidateResources = new int[taskCount][];
        candidateDurations = new int[taskCount][];
        var hasFlexibleRouting = false;
        var indexById = new LinkedHashMap<String, Integer>();
        for (var i = 0; i < taskCount; i++) {
            var task = tasks.get(i);
            indexById.put(task.getId(), i);
            durations[i] = task.getDurationMinutes();
            resources[i] = resourceById.get(task.getResource());
            var candidates = task.getCandidateResources();
            var candidateIndices = new int[candidates.size()];
            for (var c = 0; c < candidates.size(); c++) {
                candidateIndices[c] = resourceById.get(candidates.get(c));
            }
            candidateResources[i] = candidateIndices;
            candidateDurations[i] = task.getCandidateDurations();
            if (candidateIndices.length > 1) {
                hasFlexibleRouting = true;
            }
        }
        resourceCount = resourceById.size();
        flexibleRouting = hasFlexibleRouting;

        predecessorCount = new int[taskCount];
        for (var i = 0; i < taskCount; i++) {
            successors.add(new ArrayList<>());
        }
        dependencyFollowsDuration = new boolean[solution.getDependencyList().size()];
        var dependencyIndex = 0;
        for (var dependency : solution.getDependencyList()) {
            var from = indexById.get(dependency.predecessorId());
            var to = indexById.get(dependency.successorId());
            var followsDuration = dependency.predecessorAnchor() == DependencyAnchor.END;
            var anchorOffset = followsDuration ? durations[from] : 0;
            lowFrom.add(from);
            lowTo.add(to);
            lowOffset.add(anchorOffset + dependency.minimumDelay());
            dependencyBaseOffset.add(dependency.minimumDelay());
            dependencyFollowsDuration[dependencyIndex++] = followsDuration;
            if (dependency.maximumDelay() != Integer.MAX_VALUE) {
                upFrom.add(from);
                upTo.add(to);
                upCap.add(anchorOffset + dependency.maximumDelay());
            }
            predecessorCount[to]++;
            successors.get(from).add(to);
        }

        var resourcesByIndex = new ProductionResource[resourceCount];
        for (var entry : resourceById.entrySet()) {
            resourcesByIndex[entry.getValue()] = entry.getKey();
        }
        resourceByIndex = List.of(resourcesByIndex);
        var gridByResource = new HashMap<ProductionResource, TimeGrid>();
        for (var calendar : solution.getCalendarList()) {
            gridByResource.put(calendar.resource(), calendar.timeGrid());
        }
        timeGrids = new TimeGrid[resourceCount];
        for (var i = 0; i < resourceCount; i++) {
            timeGrids[i] = gridByResource.getOrDefault(resourcesByIndex[i], TimeGrid.ALL_DAY);
        }
        var orderList = solution.getOrderList();
        orderCount = orderList.size();
        var orderIndexById = new HashMap<ProductionOrder, Integer>();
        dueMinutes = new int[orderCount];
        orderWeights = new int[orderCount];
        for (var i = 0; i < orderCount; i++) {
            var order = orderList.get(i);
            orderIndexById.put(order, i);
            dueMinutes[i] = order.dueMinute();
            orderWeights[i] = order.weight();
        }
        orderOfTask = new int[taskCount];
        for (var i = 0; i < taskCount; i++) {
            var order = tasks.get(i).getOrder();
            orderOfTask[i] = order == null ? -1 : orderIndexById.get(order);
        }
        jobChains = GifflerThompson.jobChains(solution);
    }

    /**
     * @param solution the planning problem
     * @return the indexed construction model of the solution
     */
    static ConstructionModel from(ProductionSchedule solution) {
        return new ConstructionModel(solution);
    }

    /**
     * @param index the dense resource index
     * @return the resource with the given index
     */
    ProductionResource resourceAt(int index) {
        return resourceByIndex.get(index);
    }
}
