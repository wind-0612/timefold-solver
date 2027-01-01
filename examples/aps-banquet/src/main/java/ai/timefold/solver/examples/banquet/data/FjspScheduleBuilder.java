package ai.timefold.solver.examples.banquet.data;

import java.util.ArrayList;
import java.util.Comparator;

import ai.timefold.solver.examples.banquet.common.CandidateDurations;
import ai.timefold.solver.examples.banquet.common.StartTimes;
import ai.timefold.solver.examples.banquet.domain.BanquetSchedule;
import ai.timefold.solver.examples.banquet.domain.CookingTask;
import ai.timefold.solver.examples.banquet.domain.KitchenResource;
import ai.timefold.solver.examples.banquet.domain.TaskDependency;

/**
 * Builds the banquet schedule of a flexible job shop instance and assigns every flexible operation
 * to the candidate machine with the lowest completion load, longest operations first.
 */
final class FjspScheduleBuilder {

    private FjspScheduleBuilder() {
    }

    static BanquetSchedule build(FjspInstance instance) {
        var operationList = instance.operationList();
        var taskCount = operationList.size();
        var machineCount = instance.machineCount();
        var loads = new int[machineCount];
        var assignedMachineIds = new int[taskCount];
        var flexibleTasks = new ArrayList<Integer>();
        for (var task = 0; task < taskCount; task++) {
            var operation = operationList.get(task);
            var candidates = operation.candidateMachines();
            if (candidates.length == 1) {
                assignedMachineIds[task] = candidates[0];
                loads[candidates[0]] += operation.processingTimes()[0];
            } else {
                flexibleTasks.add(task);
            }
        }
        flexibleTasks.sort(Comparator
                .comparingInt((Integer task) -> CandidateDurations.minimumDuration(operationList.get(task).processingTimes()))
                .reversed());
        for (var task : flexibleTasks) {
            var operation = operationList.get(task);
            var candidates = operation.candidateMachines();
            var processingTimes = operation.processingTimes();
            var bestMachine = candidates[0];
            var bestCompletion = loads[bestMachine] + processingTimes[0];
            for (var candidate = 1; candidate < candidates.length; candidate++) {
                var completion = loads[candidates[candidate]] + processingTimes[candidate];
                if (completion < bestCompletion) {
                    bestMachine = candidates[candidate];
                    bestCompletion = completion;
                }
            }
            assignedMachineIds[task] = bestMachine;
            loads[bestMachine] += CandidateDurations.durationFor(bestMachine, candidates, processingTimes);
        }

        var machines = new KitchenResource[machineCount];
        for (var machine = 0; machine < machineCount; machine++) {
            machines[machine] = InstanceSupport.machine(machine);
        }
        var taskList = new ArrayList<CookingTask>(taskCount);
        var dependencyList = new ArrayList<TaskDependency>();
        var maxDurationSum = 0;
        String previousTaskId = null;
        for (var task = 0; task < taskCount; task++) {
            var operation = operationList.get(task);
            var taskId = InstanceSupport.taskId(operation.job(), operation.operation());
            var candidateResources = new ArrayList<KitchenResource>(operation.candidateMachines().length);
            for (var machine : operation.candidateMachines()) {
                candidateResources.add(machines[machine]);
            }
            taskList.add(new CookingTask(taskId, InstanceSupport.jobName(operation.job()),
                    InstanceSupport.operationName(operation.operation()), machines[assignedMachineIds[task]],
                    candidateResources, operation.processingTimes(), null));
            if (operation.operation() == 1) {
                previousTaskId = null;
            }
            if (previousTaskId != null) {
                dependencyList.add(InstanceSupport.jobChainDependency(previousTaskId, taskId));
            }
            previousTaskId = taskId;
            maxDurationSum += CandidateDurations.maximumDuration(operation.processingTimes());
        }
        return new BanquetSchedule(taskList, dependencyList, StartTimes.upTo(maxDurationSum));
    }

}
