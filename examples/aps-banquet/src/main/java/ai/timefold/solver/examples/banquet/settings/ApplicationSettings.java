package ai.timefold.solver.examples.banquet.settings;

import java.nio.file.Path;

/**
 * Central application configuration with defaults and system-property overrides.
 * <p>
 * Properties: {@code banquet.instanceRoot}, {@code banquet.jobShopFile}, {@code banquet.fjspRoot},
 * {@code banquet.defaultFjspInstance}, {@code banquet.banquetSeconds}, {@code banquet.instanceSeconds},
 * and {@code banquet.maxSearchWorkers}.
 */
public final class ApplicationSettings {

    public static final String INSTANCE_ROOT_PROPERTY = "banquet.instanceRoot";
    public static final String JOB_SHOP_FILE_PROPERTY = "banquet.jobShopFile";
    public static final String FJSP_ROOT_PROPERTY = "banquet.fjspRoot";
    public static final String DEFAULT_FJSP_INSTANCE_PROPERTY = "banquet.defaultFjspInstance";
    public static final String BANQUET_SECONDS_PROPERTY = "banquet.banquetSeconds";
    public static final String INSTANCE_SECONDS_PROPERTY = "banquet.instanceSeconds";
    public static final String MAX_SEARCH_WORKERS_PROPERTY = "banquet.maxSearchWorkers";

    private static final String DEFAULT_INSTANCE_ROOT =
            "D:/morewis/应用产品部/产品管理资料/研发/VPS/算例";
    private static final String DEFAULT_JOB_SHOP_FILE_NAME = "jobshop1.txt";
    private static final String DEFAULT_FLOW_SHOP_FILE_NAME = "flowshop1.txt";
    private static final String DEFAULT_DEMIRKOL_DIRECTORY_NAME = "DemirkolBenchmarksJobShop";
    private static final String DEFAULT_FJSP_ROOT_NAME = "fjsp-instances-main";
    private static final String DEFAULT_FJSP_INSTANCE = "hurink/edata/la01.txt";
    private static final long DEFAULT_BANQUET_SECONDS = 5L;
    private static final long DEFAULT_INSTANCE_SECONDS = 10L;
    private static final int DEFAULT_MAX_SEARCH_WORKERS = 8;

    private ApplicationSettings() {
    }

    /** @return the directory that contains all benchmark instances. */
    public static Path instanceRoot() {
        return Path.of(System.getProperty(INSTANCE_ROOT_PROPERTY, DEFAULT_INSTANCE_ROOT));
    }

    /** @return the OR-Library job shop instance file. */
    public static Path jobShopFile() {
        return configuredPath(JOB_SHOP_FILE_PROPERTY, instanceRoot().resolve(DEFAULT_JOB_SHOP_FILE_NAME));
    }

    /** @return the OR-Library flow shop instance file. */
    public static Path flowShopFile() {
        return instanceRoot().resolve(DEFAULT_FLOW_SHOP_FILE_NAME);
    }

    /** @return the directory of the Demirkol job shop benchmark instances. */
    public static Path demirkolDirectory() {
        return instanceRoot().resolve(DEFAULT_DEMIRKOL_DIRECTORY_NAME);
    }

    /** @return the root directory of the flexible job shop instance collection. */
    public static Path fjspRoot() {
        return configuredPath(FJSP_ROOT_PROPERTY, instanceRoot().resolve(DEFAULT_FJSP_ROOT_NAME));
    }

    /** @return the default instance name below {@link #fjspRoot()}. */
    public static String defaultFjspInstance() {
        var configuredInstance = configuredValue(DEFAULT_FJSP_INSTANCE_PROPERTY);
        return configuredInstance == null ? DEFAULT_FJSP_INSTANCE : configuredInstance;
    }

    /** @return the solve time in seconds for the built-in banquet plans. */
    public static long banquetSeconds() {
        return positiveLong(BANQUET_SECONDS_PROPERTY, DEFAULT_BANQUET_SECONDS);
    }

    /** @return the default solve time in seconds for an instance file. */
    public static long instanceSolveSeconds() {
        return positiveLong(INSTANCE_SECONDS_PROPERTY, DEFAULT_INSTANCE_SECONDS);
    }

    /** @return the maximum number of construction search worker threads. */
    public static int maxSearchWorkers() {
        return positiveInt(MAX_SEARCH_WORKERS_PROPERTY,
                Math.min(DEFAULT_MAX_SEARCH_WORKERS, Runtime.getRuntime().availableProcessors()));
    }

    private static String configuredValue(String propertyName) {
        var rawValue = System.getProperty(propertyName);
        return rawValue == null || rawValue.isBlank() ? null : rawValue.trim();
    }

    private static Path configuredPath(String propertyName, Path defaultValue) {
        var configuredValue = configuredValue(propertyName);
        return configuredValue == null ? defaultValue : Path.of(configuredValue);
    }

    private static long positiveLong(String propertyName, long defaultValue) {
        var configuredValue = configuredValue(propertyName);
        return configuredValue == null ? defaultValue : parsePositive(propertyName, configuredValue, "long");
    }

    private static int positiveInt(String propertyName, int defaultValue) {
        var configuredValue = configuredValue(propertyName);
        if (configuredValue == null) {
            return defaultValue;
        }
        var value = parsePositive(propertyName, configuredValue, "int");
        if (value > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(
                    "The value (%s) of system property (%s) must be a positive int."
                            .formatted(configuredValue, propertyName));
        }
        return (int) value;
    }

    private static long parsePositive(String propertyName, String configuredValue, String typeName) {
        final long value;
        try {
            value = Long.parseLong(configuredValue);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(
                    "The value (%s) of system property (%s) must be a positive %s."
                            .formatted(configuredValue, propertyName, typeName),
                    e);
        }
        if (value <= 0) {
            throw new IllegalArgumentException(
                    "The value (%s) of system property (%s) must be positive."
                            .formatted(configuredValue, propertyName));
        }
        return value;
    }
}
