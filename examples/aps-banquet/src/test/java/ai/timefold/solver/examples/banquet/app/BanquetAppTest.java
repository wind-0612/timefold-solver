package ai.timefold.solver.examples.banquet.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.IntStream;

import ai.timefold.solver.core.api.score.HardMediumSoftScore;
import ai.timefold.solver.examples.banquet.domain.BanquetSchedule;
import ai.timefold.solver.examples.banquet.domain.CookingTask;
import ai.timefold.solver.examples.banquet.domain.KitchenResource;

import org.junit.jupiter.api.Test;

class BanquetAppTest {

    @Test
    void printSolutionListsEveryTaskOfADynamicMachine() {
        var schedule = new BanquetSchedule(
                List.of(new CookingTask("J1-O1", "作业 J1", "工序 1", KitchenResource.of("M0"), 3, 0),
                        new CookingTask("J2-O1", "作业 J2", "工序 1", KitchenResource.of("M0"), 4, 5)),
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
