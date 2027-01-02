package ai.timefold.solver.examples.banquet.data;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import ai.timefold.solver.examples.banquet.common.InstanceFiles;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;

/** Reads job shop instances into the APS domain model, from OR-Library files or headerless instance files. */
public final class JobShopData {

    private static final String INSTANCE_PREFIX = "instance ";

    private JobShopData() {
    }

    /**
     * Returns the instance names of an OR-Library job shop file, in file order,
     * or the file names without extension of a headerless instance directory, sorted.
     *
     * @param path the OR-Library file or the headerless instance directory
     * @return the available instance names
     * @throws IOException when the path cannot be read
     */
    public static List<String> listInstances(Path path) throws IOException {
        if (Files.isDirectory(path)) {
            return InstanceFiles.listTextFileBaseNames(path);
        }
        var names = new ArrayList<String>();
        for (var line : Files.readAllLines(path)) {
            var trimmed = line.trim();
            if (trimmed.startsWith(INSTANCE_PREFIX)) {
                names.add(trimmed.substring(INSTANCE_PREFIX.length()).trim());
            }
        }
        return names;
    }

    /**
     * @param source the OR-Library file or the instance directory
     * @return the name used when no instance name is passed on the command line
     * @throws IOException when the source cannot be read
     */
    public static String defaultInstanceName(Path source) throws IOException {
        var names = listInstances(source);
        if (!names.isEmpty()) {
            return names.contains("ft06") ? "ft06" : names.getFirst();
        }
        return InstanceFiles.baseName(source);
    }

    /**
     * @param path the OR-Library file or the instance directory
     * @param instanceName the instance name, optionally with the text extension for a headerless file
     * @return a planning problem for the named instance
     * @throws IOException when the instance file cannot be read
     * @throws IllegalArgumentException when the instance is not found
     */
    public static ProductionSchedule createSchedule(Path path, String instanceName) throws IOException {
        if (Files.isDirectory(path)) {
            return createSchedule(InstanceFiles.resolveTextFile(path, instanceName), instanceName);
        }
        var lines = Files.readAllLines(path);
        var parser = new JobShopInstanceParser(lines);
        for (var i = 0; i < lines.size(); i++) {
            var trimmed = lines.get(i).trim();
            if (trimmed.startsWith(INSTANCE_PREFIX)
                    && trimmed.substring(INSTANCE_PREFIX.length()).trim().equals(instanceName)) {
                return parser.parseFrom(i + 1, instanceName);
            }
        }
        if (parser.isHeaderless()) {
            var fileName = path.getFileName().toString();
            if (instanceName.equals(InstanceFiles.baseName(path)) || instanceName.equals(fileName)) {
                return parser.parseHeaderless(instanceName);
            }
        }
        throw new IllegalArgumentException("Instance (%s) not found in (%s).".formatted(instanceName, path));
    }
}
