package ai.timefold.solver.examples.banquet.domain;

/** An exclusive resource, such as a kitchen station or a job shop machine. */
public record KitchenResource(String id, String displayName) {

    public static final KitchenResource PREPARATION = new KitchenResource("PREPARATION", "配菜员");
    public static final KitchenResource FRYER = new KitchenResource("FRYER", "炸锅");
    public static final KitchenResource STEAMER = new KitchenResource("STEAMER", "蒸锅");
    public static final KitchenResource WOK = new KitchenResource("WOK", "炒锅");

    /**
     * @param id the machine identifier, for example {@code "M0"}
     * @return a machine resource identified by its number in a job shop instance
     */
    public static KitchenResource of(String id) {
        return new KitchenResource(id, id);
    }

    /** @return the display name of this resource. */
    public String getDisplayName() {
        return displayName;
    }
}
