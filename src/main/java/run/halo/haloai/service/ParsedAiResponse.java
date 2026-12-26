package run.halo.haloai.service;

/**
 * Normalized JSON payload produced by the model.
 */
public record ParsedAiResponse(
    String reply,
    String action,
    String replacementHtml,
    String summary
) {
}
