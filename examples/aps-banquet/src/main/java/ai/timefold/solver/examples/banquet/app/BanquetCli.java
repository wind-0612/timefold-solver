package ai.timefold.solver.examples.banquet.app;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;

import ai.timefold.solver.examples.banquet.data.JobShopData;
import ai.timefold.solver.examples.banquet.settings.ApplicationSettings;

/**
 * Unified command-line entry point.
 * <p>
 * Commands: {@code banquet} (default), {@code jobshop}, {@code fjsp}, {@code gantt}, {@code resolve}, and {@code help}.
 */
public final class BanquetCli {

    static final String USAGE = """
            Usage:
              banquet [banquet] [seconds]                    Run the built-in banquet plans.
              banquet jobshop [source] [instance] [seconds]  Run a job shop instance file or directory.
              banquet fjsp [root] [instance] [seconds]       Run an FJSP instance.
              banquet gantt [seconds] [output.html]          Export solved plans as an HTML resource Gantt chart.
              banquet resolve [request.txt] [output.html]    Re-solve with pinned user adjustments.
              banquet help                                   Print this message.
            Defaults come from ApplicationSettings and its system properties.""";

    private BanquetCli() {
    }

    /**
     * @param args the command and its arguments
     * @throws Exception when an instance cannot be read or solved
     */
    public static void main(String[] args) throws Exception {
        var command = parse(args);
        switch (command) {
            case BanquetCommand(var seconds) -> BanquetApp.run(seconds);
            case JobShopCommand(var source, var instanceName, var seconds) ->
                JobShopApp.run(source, instanceName, seconds);
            case FjspCommand(var root, var instanceName, var seconds) ->
                FjspApp.run(root, instanceName, seconds);
            case GanttCommand(var seconds, var output) -> GanttApp.run(seconds, output);
            case ResolveCommand(var request, var output) -> RescheduleApp.run(request, output);
            case HelpCommand ignored -> System.out.println(USAGE);
        }
    }

    /**
     * @param args the command and its arguments
     * @return the parsed command
     * @throws IOException when the default job shop instance name cannot be read
     */
    static Command parse(String[] args) throws IOException {
        if (args.length == 0) {
            return new BanquetCommand(ApplicationSettings.banquetSeconds());
        }
        var optionArgs = Arrays.copyOfRange(args, 1, args.length);
        return switch (args[0]) {
            case "banquet" -> new BanquetCommand(optionalSeconds(optionArgs, 0, ApplicationSettings.banquetSeconds()));
            case "jobshop" -> parseJobShop(optionArgs);
            case "fjsp" -> parseFjsp(optionArgs);
            case "gantt" -> parseGantt(optionArgs);
            case "resolve" -> parseResolve(optionArgs);
            case "help", "-h", "--help" -> new HelpCommand();
            default -> throw new IllegalArgumentException(
                    "Unknown command (%s). Expected one of banquet, jobshop, fjsp, gantt, resolve, help.%n%s"
                            .formatted(args[0], USAGE));
        };
    }

    private static JobShopCommand parseJobShop(String[] args) throws IOException {
        var source = optionalPath(args, 0, ApplicationSettings.jobShopFile());
        var instanceName = optionalValue(args, 1);
        if (instanceName == null) {
            instanceName = JobShopData.defaultInstanceName(source);
        }
        var seconds = optionalSeconds(args, 2, ApplicationSettings.instanceSolveSeconds());
        return new JobShopCommand(source, instanceName, seconds);
    }

    private static FjspCommand parseFjsp(String[] args) {
        var root = optionalPath(args, 0, ApplicationSettings.fjspRoot());
        var instanceName = optionalString(args, 1, ApplicationSettings.defaultFjspInstance());
        var seconds = optionalSeconds(args, 2, ApplicationSettings.instanceSolveSeconds());
        return new FjspCommand(root, instanceName, seconds);
    }

    private static GanttCommand parseGantt(String[] args) {
        var seconds = optionalSeconds(args, 0, ApplicationSettings.banquetSeconds());
        var output = optionalPath(args, 1, Path.of("gantt.html"));
        return new GanttCommand(seconds, output);
    }

    private static ResolveCommand parseResolve(String[] args) {
        var request = optionalPath(args, 0, Path.of("reschedule-request.txt"));
        var output = optionalPath(args, 1, Path.of("gantt.html"));
        return new ResolveCommand(request, output);
    }

    private static String optionalValue(String[] args, int index) {
        return args.length > index && !args[index].isBlank() ? args[index].trim() : null;
    }

    private static String optionalString(String[] args, int index, String defaultValue) {
        var value = optionalValue(args, index);
        return value == null ? defaultValue : value;
    }

    private static Path optionalPath(String[] args, int index, Path defaultValue) {
        var value = optionalValue(args, index);
        return value == null ? defaultValue : Path.of(value);
    }

    private static long optionalSeconds(String[] args, int index, long defaultValue) {
        var value = optionalValue(args, index);
        if (value == null) {
            return defaultValue;
        }
        final long seconds;
        try {
            seconds = Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    "The seconds value (%s) must be a positive integer.".formatted(value), e);
        }
        if (seconds <= 0) {
            throw new IllegalArgumentException("The seconds value (%s) must be positive.".formatted(value));
        }
        return seconds;
    }

    sealed interface Command permits BanquetCommand, JobShopCommand, FjspCommand, GanttCommand, ResolveCommand,
            HelpCommand {
    }

    record BanquetCommand(long seconds) implements Command {
    }

    record JobShopCommand(Path source, String instanceName, long seconds) implements Command {
    }

    record FjspCommand(Path root, String instanceName, long seconds) implements Command {
    }

    record GanttCommand(long seconds, Path output) implements Command {
    }

    record ResolveCommand(Path request, Path output) implements Command {
    }

    record HelpCommand() implements Command {
    }
}
