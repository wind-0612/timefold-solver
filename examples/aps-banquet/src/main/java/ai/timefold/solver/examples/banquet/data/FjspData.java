package ai.timefold.solver.examples.banquet.data;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import ai.timefold.solver.examples.banquet.common.InstanceFiles;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;

/**
 * Reads flexible job shop instances in the fjsp-instances format into the APS domain model.
 * <p>
 * Every operation has one processing time per candidate machine.
 * Each operation is assigned to the candidate machine with the lowest completion load,
 * longest operations first.
 */
public final class FjspData {

    private FjspData() {
    }

    /**
     * @param root the instance root directory
     * @return the relative paths of all instance files below the root directory, sorted
     * @throws IOException when the directory tree cannot be read
     */
    public static List<String> listInstances(Path root) throws IOException {
        return InstanceFiles.listTextFilesRecursively(root);
    }

    /**
     * @param root the instance root directory
     * @param instanceName the relative instance path, for example {@code hurink/edata/la01.txt}
     * @return a planning problem for the named instance
     * @throws IOException when the instance file cannot be read
     */
    public static ProductionSchedule createSchedule(Path root, String instanceName) throws IOException {
        return createSchedule(root.resolve(instanceName));
    }

    /**
     * @param file the instance file
     * @return a planning problem for the given instance file
     * @throws IOException when the instance file cannot be read
     */
    public static ProductionSchedule createSchedule(Path file) throws IOException {
        return FjspScheduleBuilder.build(FjspInstanceParser.parse(file));
    }
}
