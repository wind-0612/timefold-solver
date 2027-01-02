package ai.timefold.solver.examples.banquet.construction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Random;

import ai.timefold.solver.examples.banquet.common.TimeGrid;
import ai.timefold.solver.examples.banquet.domain.DependencyAnchor;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;

/**
 * Giffler-Thompson active schedule generator for pure job shop instances.
 * <p>
 * It is applicable only when every dependency is a job precedence
 * ({@code END} anchor, minimum delay 0, no maximum delay)
 * and every task has at most one predecessor and one successor.
 */
public final class GifflerThompson {

    /** Priority rule used to select an operation from the conflict set. */
    public enum Rule {
        /** Uniform random selection. */
        RANDOM,
        /** Shortest processing time first. */
        SPT,
        /** Longest processing time first. */
        LPT,
        /** Most work remaining first. */
        MWKR,
        /** Least work remaining first. */
        LWKR,
        /** Most operations remaining first. */
        MOPNR,
        /** Earliest earliest-start first. */
        MIN_EST
    }

    private GifflerThompson() {
    }

    /**
     * Returns the task chains of a pure job shop instance, indexed by position in the task list,
     * or null when the instance is not a pure job shop.
     *
     * @param solution the planning problem
     * @return the job chains, or null when the solution is not a pure job shop
     */
    public static List<List<Integer>> jobChains(ProductionSchedule solution) {
        var tasks = solution.getTaskList();
        var taskCount = tasks.size();
        var indexById = new HashMap<String, Integer>();
        for (var i = 0; i < taskCount; i++) {
            indexById.put(tasks.get(i).getId(), i);
        }
        var predecessor = new int[taskCount];
        var successor = new int[taskCount];
        Arrays.fill(predecessor, -1);
        Arrays.fill(successor, -1);
        for (var dependency : solution.getDependencyList()) {
            if (dependency.predecessorAnchor() != DependencyAnchor.END
                    || dependency.minimumDelay() != 0
                    || dependency.maximumDelay() != Integer.MAX_VALUE) {
                return null;
            }
            var from = indexById.get(dependency.predecessorId());
            var to = indexById.get(dependency.successorId());
            if (from == null || to == null || predecessor[to] != -1 || successor[from] != -1) {
                return null;
            }
            predecessor[to] = from;
            successor[from] = to;
        }
        var chains = new ArrayList<List<Integer>>();
        var visited = new boolean[taskCount];
        for (var i = 0; i < taskCount; i++) {
            if (predecessor[i] != -1) {
                continue;
            }
            var chain = new ArrayList<Integer>();
            var current = i;
            while (current != -1) {
                if (visited[current]) {
                    return null;
                }
                visited[current] = true;
                chain.add(current);
                current = successor[current];
            }
            chains.add(chain);
        }
        for (var i = 0; i < taskCount; i++) {
            if (!visited[i]) {
                // A cycle exists.
                return null;
            }
        }
        return chains;
    }

    /**
     * Generates one active schedule as resource task orders with a uniform random conflict selection.
     *
     * @param jobs the task chains per job
     * @param resourceCount the number of resources
     * @param resources the resource index per task
     * @param durations the duration per task
     * @param random the random source
     * @return the task order per resource
     */
    public static List<List<Integer>> orders(List<List<Integer>> jobs, int resourceCount, int[] resources,
            int[] durations, Random random) {
        return orders(jobs, resourceCount, resources, durations, random, Rule.RANDOM);
    }

    /**
     * Generates one active schedule as resource task orders using the given priority rule.
     *
     * @param jobs the task chains per job
     * @param resourceCount the number of resources
     * @param resources the resource index per task
     * @param durations the duration per task
     * @param random the random source
     * @param rule the priority rule for conflict selection
     * @return the task order per resource
     */
    public static List<List<Integer>> orders(List<List<Integer>> jobs, int resourceCount, int[] resources,
            int[] durations, Random random, Rule rule) {
        return orders(jobs, resourceCount, resources, durations, random, rule, null);
    }

    /**
     * Generates one active schedule as resource task orders using the given priority rule and resource calendars.
     *
     * @param jobs the task chains per job
     * @param resourceCount the number of resources
     * @param resources the resource index per task
     * @param durations the duration per task
     * @param random the random source
     * @param rule the priority rule for conflict selection
     * @param timeGrids the working windows per resource, or null for a 24x7 calendar
     * @return the task order per resource, or null when no operation fits a working window
     */
    public static List<List<Integer>> orders(List<List<Integer>> jobs, int resourceCount, int[] resources,
            int[] durations, Random random, Rule rule, TimeGrid[] timeGrids) {
        var jobCount = jobs.size();
        var taskCount = 0;
        var remainingWork = new int[jobCount];
        var remainingOperations = new int[jobCount];
        for (var j = 0; j < jobCount; j++) {
            var job = jobs.get(j);
            remainingOperations[j] = job.size();
            for (var task : job) {
                taskCount++;
                remainingWork[j] += durations[task];
            }
        }
        var nextIndex = new int[jobCount];
        var jobReady = new int[jobCount];
        var machineReady = new int[resourceCount];
        var earliestStart = new int[jobCount];
        var earliestCompletion = new int[jobCount];
        var orders = new ArrayList<List<Integer>>(resourceCount);
        for (var r = 0; r < resourceCount; r++) {
            orders.add(new ArrayList<>());
        }
        var scheduled = 0;
        var conflict = new ArrayList<Integer>();
        while (scheduled < taskCount) {
            var bestCompletion = Integer.MAX_VALUE;
            var bestJob = -1;
            for (var j = 0; j < jobCount; j++) {
                if (nextIndex[j] >= jobs.get(j).size()) {
                    continue;
                }
                var task = jobs.get(j).get(nextIndex[j]);
                var machine = resources[task];
                var ready = Math.max(jobReady[j], machineReady[machine]);
                earliestStart[j] = timeGrids == null ? ready : timeGrids[machine].nextStart(ready, durations[task]);
                earliestCompletion[j] = earliestStart[j] < 0 ? Integer.MAX_VALUE
                        : earliestStart[j] + durations[task];
                if (earliestCompletion[j] < bestCompletion) {
                    bestCompletion = earliestCompletion[j];
                    bestJob = j;
                }
            }
            if (bestJob < 0) {
                return null;
            }
            var conflictMachine = resources[jobs.get(bestJob).get(nextIndex[bestJob])];
            conflict.clear();
            for (var j = 0; j < jobCount; j++) {
                if (nextIndex[j] >= jobs.get(j).size()) {
                    continue;
                }
                var task = jobs.get(j).get(nextIndex[j]);
                if (resources[task] == conflictMachine && earliestStart[j] < bestCompletion) {
                    conflict.add(j);
                }
            }
            var chosenJob = conflict.isEmpty() ? bestJob
                    : select(jobs, conflict, nextIndex, durations, earliestStart, remainingWork, remainingOperations,
                            random, rule);
            var chosenTask = jobs.get(chosenJob).get(nextIndex[chosenJob]);
            var start = earliestStart[chosenJob];
            orders.get(conflictMachine).add(chosenTask);
            jobReady[chosenJob] = start + durations[chosenTask];
            machineReady[conflictMachine] = start + durations[chosenTask];
            remainingWork[chosenJob] -= durations[chosenTask];
            remainingOperations[chosenJob]--;
            nextIndex[chosenJob]++;
            scheduled++;
        }
        return orders;
    }

    private static int select(List<List<Integer>> jobs, List<Integer> conflict, int[] nextIndex, int[] durations,
            int[] earliestStart, int[] remainingWork, int[] remainingOperations, Random random, Rule rule) {
        if (rule == Rule.RANDOM || conflict.size() == 1) {
            return conflict.get(random.nextInt(conflict.size()));
        }
        var selected = new ArrayList<Integer>();
        var bestKey = Long.MAX_VALUE;
        for (var job : conflict) {
            var task = jobs.get(job).get(nextIndex[job]);
            long key = switch (rule) {
                case SPT -> durations[task];
                case LPT -> -durations[task];
                case MWKR -> -remainingWork[job];
                case LWKR -> remainingWork[job];
                case MOPNR -> -remainingOperations[job];
                case MIN_EST -> earliestStart[job];
                case RANDOM -> 0;
            };
            if (key < bestKey) {
                bestKey = key;
                selected.clear();
                selected.add(job);
            } else if (key == bestKey) {
                selected.add(job);
            }
        }
        return selected.get(random.nextInt(selected.size()));
    }
}
