package ai.timefold.solver.examples.banquet.common;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Common file operations for instance directories and files. */
public final class InstanceFiles {

    private static final String TEXT_SUFFIX = ".txt";

    private InstanceFiles() {
    }

    /**
     * @param directory the instance directory
     * @return the sorted file names without extension of the direct text files in the directory
     * @throws IOException when the directory cannot be listed
     */
    public static List<String> listTextFileBaseNames(Path directory) throws IOException {
        try (var paths = Files.list(directory)) {
            return paths.filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .filter(name -> name.endsWith(TEXT_SUFFIX))
                    .map(name -> name.substring(0, name.length() - TEXT_SUFFIX.length()))
                    .sorted()
                    .toList();
        }
    }

    /**
     * @param root the instance root directory
     * @return the sorted relative paths of all text files below the root, with forward slashes
     * @throws IOException when the directory tree cannot be read
     */
    public static List<String> listTextFilesRecursively(Path root) throws IOException {
        try (Stream<Path> paths = Files.walk(root)) {
            return paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(TEXT_SUFFIX))
                    .map(path -> root.relativize(path).toString().replace('\\', '/'))
                    .sorted()
                    .toList();
        }
    }

    /**
     * @param file the instance file
     * @return the non-empty lines of the file, with surrounding whitespace removed
     * @throws IOException when the file cannot be read
     */
    public static List<String> readNonEmptyLines(Path file) throws IOException {
        var lines = new ArrayList<String>();
        for (var line : Files.readAllLines(file)) {
            var trimmed = line.trim();
            if (!trimmed.isEmpty()) {
                lines.add(trimmed);
            }
        }
        return lines;
    }

    /**
     * @param directory the instance directory
     * @param instanceName the instance name with or without the text extension
     * @return the existing instance file
     * @throws IllegalArgumentException when the directory contains no matching instance file
     */
    public static Path resolveTextFile(Path directory, String instanceName) {
        for (var candidate : List.of(directory.resolve(instanceName), directory.resolve(instanceName + TEXT_SUFFIX))) {
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        throw new IllegalArgumentException(
                "Instance (%s) not found in directory (%s).".formatted(instanceName, directory));
    }

    /**
     * @param file the file
     * @return the file name without the text extension
     */
    public static String baseName(Path file) {
        var fileName = file.getFileName().toString();
        return fileName.endsWith(TEXT_SUFFIX) ? fileName.substring(0, fileName.length() - TEXT_SUFFIX.length()) : fileName;
    }
}
