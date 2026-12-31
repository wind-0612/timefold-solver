package ai.timefold.solver.examples.banquet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class CookingTaskTest {

    @Test
    void acceptsZeroDurationForInstantaneousOperations() {
        var task = new CookingTask("J2-O10", "作业 J2", "工序 10", KitchenResource.of("M9"), 0);

        assertThat(task.getDurationMinutes()).isZero();
        assertThat(task.getEndMinute()).isNull();
    }

    @Test
    void rejectsNegativeDuration() {
        assertThatThrownBy(() -> new CookingTask("A-fry", "凉菜拼盘", "炸排骨", KitchenResource.FRYER, -1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("durationMinutes")
                .hasMessageContaining("A-fry");
    }
}
