package run.halo.haloai.config;

/**
 * Fully normalized settings snapshot for one AI request.
 */
public record AiSettings(AiModelSettings ai, BehaviorSettings behavior, CoverSettings cover) {

    public AiSettings(AiModelSettings ai, BehaviorSettings behavior) {
        this(ai, behavior, CoverSettings.defaults().normalized());
    }

    public static AiSettings defaults() {
        return new AiSettings(
            AiModelSettings.defaults().normalized(),
            BehaviorSettings.defaults().normalized(),
            CoverSettings.defaults().normalized()
        );
    }
}
