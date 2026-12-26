package run.halo.haloai.service;

/**
 * Result of checking whether the selected AI Foundation language model can be resolved.
 */
public record AiModelAvailability(boolean available, String modelLabel, String reason) {
}
