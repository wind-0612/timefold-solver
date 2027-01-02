package ai.timefold.solver.examples.banquet.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ResourceCalendarTest {

    @Test
    void copiesWindowsAndComparesByValue() {
        var windows = new int[][] { { 0, 480 }, { 600, 1080 } };
        var first = new ResourceCalendar(ProductionResource.FRYER, windows);
        var second = new ResourceCalendar(ProductionResource.FRYER, new int[][] { { 0, 480 }, { 600, 1080 } });
        windows[0][1] = 100;

        assertThat(first.windows()[0][1]).isEqualTo(480);
        assertThat(first).isEqualTo(second).hasSameHashCodeAs(second);
        assertThat(first.violationMinutes(470, 30)).isEqualTo(20);
        assertThat(first.timeGrid().nextStart(471, 10)).isEqualTo(600);
    }
}
