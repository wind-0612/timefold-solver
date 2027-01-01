package ai.timefold.solver.examples.banquet.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ApplicationSettingsTest {

    private static final String[] MANAGED_PROPERTIES = {
            ApplicationSettings.INSTANCE_ROOT_PROPERTY,
            ApplicationSettings.JOB_SHOP_FILE_PROPERTY,
            ApplicationSettings.FJSP_ROOT_PROPERTY,
            ApplicationSettings.DEFAULT_FJSP_INSTANCE_PROPERTY,
            ApplicationSettings.BANQUET_SECONDS_PROPERTY,
            ApplicationSettings.INSTANCE_SECONDS_PROPERTY,
            ApplicationSettings.MAX_SEARCH_WORKERS_PROPERTY
    };

    @AfterEach
    void clearProperties() {
        for (var property : MANAGED_PROPERTIES) {
            System.clearProperty(property);
        }
    }

    @Test
    void defaultsResolveBenchmarkPathsBelowTheInstanceRoot() {
        assertThat(ApplicationSettings.instanceRoot()).isDirectory();
        assertThat(ApplicationSettings.jobShopFile()).exists();
        assertThat(ApplicationSettings.flowShopFile()).exists();
        assertThat(ApplicationSettings.demirkolDirectory()).isDirectory();
        assertThat(ApplicationSettings.fjspRoot()).isDirectory();
        assertThat(ApplicationSettings.defaultFjspInstance()).isEqualTo("hurink/edata/la01.txt");
        assertThat(ApplicationSettings.banquetSeconds()).isEqualTo(5L);
        assertThat(ApplicationSettings.instanceSolveSeconds()).isEqualTo(10L);
        assertThat(ApplicationSettings.maxSearchWorkers()).isBetween(1, 8);
    }

    @Test
    void systemPropertiesOverrideDefaults() {
        System.setProperty(ApplicationSettings.JOB_SHOP_FILE_PROPERTY, "custom/jobshop.txt");
        System.setProperty(ApplicationSettings.FJSP_ROOT_PROPERTY, "custom/fjsp");
        System.setProperty(ApplicationSettings.DEFAULT_FJSP_INSTANCE_PROPERTY, "custom/la01.txt");
        System.setProperty(ApplicationSettings.BANQUET_SECONDS_PROPERTY, "3");
        System.setProperty(ApplicationSettings.INSTANCE_SECONDS_PROPERTY, "7");
        System.setProperty(ApplicationSettings.MAX_SEARCH_WORKERS_PROPERTY, "2");

        assertThat(ApplicationSettings.jobShopFile()).isEqualTo(Path.of("custom/jobshop.txt"));
        assertThat(ApplicationSettings.fjspRoot()).isEqualTo(Path.of("custom/fjsp"));
        assertThat(ApplicationSettings.defaultFjspInstance()).isEqualTo("custom/la01.txt");
        assertThat(ApplicationSettings.banquetSeconds()).isEqualTo(3L);
        assertThat(ApplicationSettings.instanceSolveSeconds()).isEqualTo(7L);
        assertThat(ApplicationSettings.maxSearchWorkers()).isEqualTo(2);
    }

    @Test
    void derivedPathsFollowTheInstanceRoot() {
        System.setProperty(ApplicationSettings.INSTANCE_ROOT_PROPERTY, "custom/instances");

        assertThat(ApplicationSettings.jobShopFile()).isEqualTo(Path.of("custom/instances/jobshop1.txt"));
        assertThat(ApplicationSettings.flowShopFile()).isEqualTo(Path.of("custom/instances/flowshop1.txt"));
        assertThat(ApplicationSettings.demirkolDirectory())
                .isEqualTo(Path.of("custom/instances/DemirkolBenchmarksJobShop"));
        assertThat(ApplicationSettings.fjspRoot()).isEqualTo(Path.of("custom/instances/fjsp-instances-main"));
    }

    @Test
    void rejectsNonPositiveOrMalformedNumbers() {
        System.setProperty(ApplicationSettings.BANQUET_SECONDS_PROPERTY, "0");
        System.setProperty(ApplicationSettings.MAX_SEARCH_WORKERS_PROPERTY, "many");

        assertThatThrownBy(ApplicationSettings::banquetSeconds)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(ApplicationSettings.BANQUET_SECONDS_PROPERTY)
                .hasMessageContaining("0");
        assertThatThrownBy(ApplicationSettings::maxSearchWorkers)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(ApplicationSettings.MAX_SEARCH_WORKERS_PROPERTY)
                .hasMessageContaining("many");
    }
}
