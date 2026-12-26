package run.halo.haloai.service;

/**
 * Indicates an upstream AI provider or network failure.
 */
public class AiProviderException extends RuntimeException {

    private final int status;

    public AiProviderException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }
}
