package ai.timefold.solver.examples.banquet.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

class ProductionTaskTest {

    @Test
    void acceptsZeroDurationForInstantaneousOperations() {
        var task = new ProductionTask("J2-O10", "作业 J2", "工序 10", ProductionResource.of("M9"), 0);

        assertThat(task.getDurationMinutes()).isZero();
        assertThat(task.getEndMinute()).isNull();
    }

    @Test
    void rejectsMismatchedCandidateDurations() {
        assertThatThrownBy(() -> new ProductionTask("J1-O1", "作业 J1", "工序 1", ProductionResource.of("M0"),
                List.of(ProductionResource.of("M0"), ProductionResource.of("M2")), new int[] { 5 }, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("candidateDurations")
                .hasMessageContaining("J1-O1");
    }

    @Test
    void rejectsResourceOutsideCandidates() {
        var candidates = List.of(ProductionResource.of("M2"), ProductionResource.of("M4"));

        assertThatThrownBy(
                () -> new ProductionTask("J1-O5", "作业 J1", "工序 5", ProductionResource.of("M0"), 34, candidates, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("candidateResources")
                .hasMessageContaining("J1-O5");
    }

    @Test
    void rejectsNegativeDuration() {
        assertThatThrownBy(() -> new ProductionTask("A-fry", "凉菜拼盘", "炸排骨", ProductionResource.FRYER, -1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("durationMinutes")
                .hasMessageContaining("A-fry");
    }
}
