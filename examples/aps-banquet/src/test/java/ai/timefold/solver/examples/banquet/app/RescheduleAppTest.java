package ai.timefold.solver.examples.banquet.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import ai.timefold.solver.examples.banquet.data.BanquetData;
import ai.timefold.solver.examples.banquet.solver.BanquetSolver;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class RescheduleAppTest {

    @TempDir
    Path tempDir;

    @Test
    void parsesRequestFile() throws Exception {
        var request = tempDir.resolve("reschedule-request.txt");
        Files.writeString(request, "# re-solve request\nscenario=1\nseconds=5\npin=A-steam:0\npin=B-fry:12\n");

        var parsed = RescheduleApp.parse(request);

        assertThat(parsed.scenario()).isEqualTo(1);
        assertThat(parsed.seconds()).isEqualTo(5L);
        assertThat(parsed.pins()).containsEntry("A-steam", 0).containsEntry("B-fry", 12);
    }

    @Test
    void rejectsUnknownRequestKey() throws Exception {
        var request = tempDir.resolve("bad.txt");
        Files.writeString(request, "unknown=1\n");

        assertThatThrownBy(() -> RescheduleApp.parse(request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("unknown");
    }

    @Test
    void solvePinnedKeepsPinnedTaskFixed() {
        var problem = BanquetData.createBaseSchedule();
        var solved = BanquetSolver.solve(problem, Duration.ofSeconds(1));
        var task = solved.getTaskList().get(0);
        task.setStartMinute(7);
        task.setPinned(true);

        var resolved = BanquetSolver.solvePinned(solved, Duration.ofSeconds(1));

        assertThat(resolved.getTaskList().get(0).getStartMinute()).isEqualTo(7);
        assertThat(resolved.getTaskList().get(0).isPinned()).isTrue();
    }

    @Test
    void resolvesAndExportsAdjustedSchedule() throws Exception {
        var request = tempDir.resolve("request.txt");
        Files.writeString(request, "scenario=0\nseconds=1\npin=A-steam:0\n");
        var output = tempDir.resolve("resolved.html");

        RescheduleApp.run(request, output);

        assertThat(output).exists();
        var json = Files.readString(tempDir.resolve("resolved-data.json"));
        assertThat(json).contains("\"totalWeightedTardiness\"");
        assertThat(Files.readString(output)).contains("data-bar=\"A-steam\"", "自动校验结果");
    }
}
