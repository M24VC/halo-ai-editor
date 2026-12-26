package run.halo.haloai.service;

/**
 * Provider-neutral result returned by the language model client.
 */
public record ModelGenerationResult(String text, Object output, String reasoning) {

    public ModelGenerationResult(String text, Object output) {
        this(text, output, "");
    }
}