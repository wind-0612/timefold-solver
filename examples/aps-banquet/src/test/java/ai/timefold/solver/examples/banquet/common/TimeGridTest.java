package ai.timefold.solver.examples.banquet.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import org.junit.jupiter.api.Test;

class TimeGridTest {

    @Test
    void allDayGridIsTheIdentity() {
        var grid = TimeGrid.ALL_DAY;
        assertThat(grid.fits(0, 10)).isTrue();
        assertThat(grid.fits(500, 0)).isTrue();
        assertThat(grid.nextStart(37, 12)).isEqualTo(37);
        assertThat(grid.violationMinutes(37, 12)).isZero();
        assertThat(grid.horizon()).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    void fitsRequiresTheWholeTaskInsideOneWindow() {
        var grid = new TimeGrid(new int[][] { { 0, 480 }, { 600, 1080 } });
        assertThat(grid.fits(0, 480)).isTrue();
        assertThat(grid.fits(470, 10)).isTrue();
        assertThat(grid.fits(471, 10)).isFalse();
        assertThat(grid.fits(480, 5)).isFalse();
        assertThat(grid.fits(600, 480)).isTrue();
        assertThat(grid.fits(600, 481)).isFalse();
        assertThat(grid.fits(1080, 0)).isTrue();
        assertThat(grid.fits(-1, 5)).isFalse();
    }

    @Test
    void nextStartSkipsGapsAndAlignsToTheNextWindow() {
        var grid = new TimeGrid(new int[][] { { 0, 480 }, { 600, 1080 } });
        assertThat(grid.nextStart(470, 10)).isEqualTo(470);
        assertThat(grid.nextStart(471, 10)).isEqualTo(600);
        assertThat(grid.nextStart(480, 8)).isEqualTo(600);
        assertThat(grid.nextStart(600, 480)).isEqualTo(600);
        assertThat(grid.nextStart(1078, 3)).isEqualTo(-1);
        assertThat(grid.nextStart(1080, 1)).isEqualTo(-1);
    }

    @Test
    void violationMinutesCountsOnlyOutsideMinutes() {
        var grid = new TimeGrid(new int[][] { { 0, 480 }, { 600, 1080 } });
        assertThat(grid.violationMinutes(470, 30)).isEqualTo(20);
        assertThat(grid.violationMinutes(470, 200)).isEqualTo(120);
        assertThat(grid.violationMinutes(100, 50)).isZero();
    }

    @Test
    void rejectsInvalidWindows() {
        assertThatIllegalArgumentException().isThrownBy(() -> new TimeGrid(new int[0][]));
        assertThatIllegalArgumentException().isThrownBy(() -> new TimeGrid(new int[][] { { -1, 10 } }));
        assertThatIllegalArgumentException().isThrownBy(() -> new TimeGrid(new int[][] { { 10, 10 } }));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new TimeGrid(new int[][] { { 0, 100 }, { 90, 200 } }));
    }
}
