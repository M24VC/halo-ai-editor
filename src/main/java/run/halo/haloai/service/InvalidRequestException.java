package run.halo.haloai.service;

/**
 * Indicates a malformed or unsupported request from the client.
 */
public class InvalidRequestException extends RuntimeException {
    public InvalidRequestException(String message) {
        super(message);
    }
}
