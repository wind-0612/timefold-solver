package ai.timefold.solver.examples.banquet.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.IntStream;

import ai.timefold.solver.core.api.score.HardMediumSoftScore;
import ai.timefold.solver.examples.banquet.domain.ProductionResource;
import ai.timefold.solver.examples.banquet.domain.ProductionSchedule;
import ai.timefold.solver.examples.banquet.domain.ProductionTask;

import org.junit.jupiter.api.Test;

class BanquetAppTest {

    @Test
    void printSolutionListsEveryTaskOfADynamicMachine() {
        var schedule = new ProductionSchedule(
                List.of(new ProductionTask("J1-O1", "作业 J1", "工序 1", ProductionResource.of("M0"), 3, 0),
                        new ProductionTask("J2-O1", "作业 J2", "工序 1", ProductionResource.of("M0"), 4, 5)),
                List.of(), IntStream.rangeClosed(0, 9).boxed().toList());
        schedule.setScore(HardMediumSoftScore.ofSoft(-9));
        var output = new ByteArrayOutputStream();
        var originalOut = System.out;
        try {
            System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
            BanquetApp.printSolution("test", schedule);
        } finally {
            System.setOut(originalOut);
        }

        assertThat(output.toString(StandardCharsets.UTF_8)).contains("J1-O1", "J2-O1");
    }
}
