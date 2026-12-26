package run.halo.haloai.service;

/**
 * Positive and negative prompts prepared for one cover image request.
 */
public record CoverPrompt(String prompt, String negativePrompt) {
}