package ai.timefold.solver.examples.banquet.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;

import ai.timefold.solver.examples.banquet.settings.ApplicationSettings;

import org.junit.jupiter.api.Test;

class BanquetCliTest {

    @Test
    void defaultsToBanquetCommand() throws Exception {
        assertThat(BanquetCli.parse(new String[0]))
                .isEqualTo(new BanquetCli.BanquetCommand(ApplicationSettings.banquetSeconds()));
        assertThat(BanquetCli.parse(new String[] { "banquet", "3" }))
                .isEqualTo(new BanquetCli.BanquetCommand(3L));
        assertThat(BanquetCli.parse(new String[] { "banquet", "" }))
                .isEqualTo(new BanquetCli.BanquetCommand(ApplicationSettings.banquetSeconds()));
    }

    @Test
    void parsesJobShopCommandWithDefaultsAndOverrides() throws Exception {
        var defaultSource = ApplicationSettings.jobShopFile();
        var defaultCommand = (BanquetCli.JobShopCommand) BanquetCli.parse(new String[] { "jobshop" });

        assertThat(defaultCommand.source()).isEqualTo(defaultSource);
        assertThat(defaultCommand.instanceName()).isEqualTo("ft06");
        assertThat(defaultCommand.seconds()).isEqualTo(ApplicationSettings.instanceSolveSeconds());

        var explicitCommand = (BanquetCli.JobShopCommand) BanquetCli.parse(
                new String[] { "jobshop", defaultSource.toString(), "la01", "7" });

        assertThat(explicitCommand.source()).isEqualTo(defaultSource);
        assertThat(explicitCommand.instanceName()).isEqualTo("la01");
        assertThat(explicitCommand.seconds()).isEqualTo(7L);
    }

    @Test
    void parsesFjspCommandWithDefaultsAndOverrides() throws Exception {
        var defaultCommand = (BanquetCli.FjspCommand) BanquetCli.parse(new String[] { "fjsp" });

        assertThat(defaultCommand.root()).isEqualTo(ApplicationSettings.fjspRoot());
        assertThat(defaultCommand.instanceName()).isEqualTo(ApplicationSettings.defaultFjspInstance());
        assertThat(defaultCommand.seconds()).isEqualTo(ApplicationSettings.instanceSolveSeconds());

        var explicitCommand = (BanquetCli.FjspCommand) BanquetCli.parse(
                new String[] { "fjsp", "custom/root", "custom/la01.txt", "4" });

        assertThat(explicitCommand.root()).isEqualTo(Path.of("custom/root"));
        assertThat(explicitCommand.instanceName()).isEqualTo("custom/la01.txt");
        assertThat(explicitCommand.seconds()).isEqualTo(4L);
    }

    @Test
    void parsesHelpCommand() throws Exception {
        assertThat(BanquetCli.parse(new String[] { "help" })).isInstanceOf(BanquetCli.HelpCommand.class);
        assertThat(BanquetCli.parse(new String[] { "-h" })).isInstanceOf(BanquetCli.HelpCommand.class);
        assertThat(BanquetCli.parse(new String[] { "--help" })).isInstanceOf(BanquetCli.HelpCommand.class);
    }

    @Test
    void rejectsUnknownCommandAndInvalidSeconds() {
        assertThatThrownBy(() -> BanquetCli.parse(new String[] { "unknown" }))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("unknown")
                .hasMessageContaining("banquet")
                .hasMessageContaining("jobshop")
                .hasMessageContaining("fjsp");
        assertThatThrownBy(() -> BanquetCli.parse(new String[] { "banquet", "many" }))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("seconds")
                .hasMessageContaining("many");
        assertThatThrownBy(() -> BanquetCli.parse(new String[] { "banquet", "0" }))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("seconds")
                .hasMessageContaining("0");
    }
}
