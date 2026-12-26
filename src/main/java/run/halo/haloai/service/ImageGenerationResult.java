package run.halo.haloai.service;

import java.util.List;

/**
 * Provider-neutral image generation result returned to the cover service.
 */
public record ImageGenerationResult(
    String base64,
    String url,
    String mediaType,
    String filename,
    String modelLabel,
    List<String> warnings
) {
}
