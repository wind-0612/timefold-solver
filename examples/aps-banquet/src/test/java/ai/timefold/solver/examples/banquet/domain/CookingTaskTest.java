package ai.timefold.solver.examples.banquet.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

class CookingTaskTest {

    @Test
    void acceptsZeroDurationForInstantaneousOperations() {
        var task = new CookingTask("J2-O10", "作业 J2", "工序 10", KitchenResource.of("M9"), 0);

        assertThat(task.getDurationMinutes()).isZero();
        assertThat(task.getEndMinute()).isNull();
    }

    @Test
    void rejectsMismatchedCandidateDurations() {
        assertThatThrownBy(() -> new CookingTask("J1-O1", "作业 J1", "工序 1", KitchenResource.of("M0"),
                List.of(KitchenResource.of("M0"), KitchenResource.of("M2")), new int[] { 5 }, 0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("candidateDurations")
                .hasMessageContaining("J1-O1");
    }

    @Test
    void rejectsResourceOutsideCandidates() {
        var candidates = List.of(KitchenResource.of("M2"), KitchenResource.of("M4"));

        assertThatThrownBy(
                () -> new CookingTask("J1-O5", "作业 J1", "工序 5", KitchenResource.of("M0"), 34, candidates, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("candidateResources")
                .hasMessageContaining("J1-O5");
    }

    @Test
    void rejectsNegativeDuration() {
        assertThatThrownBy(() -> new CookingTask("A-fry", "凉菜拼盘", "炸排骨", KitchenResource.FRYER, -1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("durationMinutes")
                .hasMessageContaining("A-fry");
    }
}
