package run.halo.haloai.dto;

/**
 * Structured result returned by the AI assistant.
 */
public record AssistantChatResponse(
    String reply,
    String action,
    String replacementHtml,
    String summary,
    String model,
    String reasoning
) {
}