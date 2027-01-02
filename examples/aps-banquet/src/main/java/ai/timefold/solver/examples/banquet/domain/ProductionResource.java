package ai.timefold.solver.examples.banquet.domain;

/** An exclusive production resource that processes at most one task at a time, such as a machine or a kitchen station. */
public record ProductionResource(String id, String displayName) {

    public static final ProductionResource PREPARATION = new ProductionResource("PREPARATION", "配菜员");
    public static final ProductionResource FRYER = new ProductionResource("FRYER", "炸锅");
    public static final ProductionResource STEAMER = new ProductionResource("STEAMER", "蒸锅");
    public static final ProductionResource WOK = new ProductionResource("WOK", "炒锅");

    /**
     * @param id the machine identifier, for example {@code "M0"}
     * @return a machine resource identified by its number in a job shop instance
     */
    public static ProductionResource of(String id) {
        return new ProductionResource(id, id);
    }

    /** @return the display name of this resource. */
    public String getDisplayName() {
        return displayName;
    }
}
