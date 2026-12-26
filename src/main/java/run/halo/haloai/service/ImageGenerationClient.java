package run.halo.haloai.service;

import reactor.core.publisher.Mono;
import run.halo.haloai.config.CoverSettings;

/**
 * Boundary for cover image generation backed by Halo AI Foundation.
 */
public interface ImageGenerationClient {

    Mono<ImageGenerationResult> generateImage(
        CoverSettings settings, String prompt, String negativePrompt, String aspectRatio);

    Mono<AiModelAvailability> check(CoverSettings settings);
}
