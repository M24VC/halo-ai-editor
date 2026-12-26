package run.halo.haloai.dto;

/**
 * One server-sent event emitted by the live document writing endpoint.
 */
public record AssistantStreamEvent(
    String type,
    String html,
    int chars,
    String message,
    String model,
    String summary,
    String reasoning
) {

    public static AssistantStreamEvent status(String message) {
        return new AssistantStreamEvent("status", "", 0, message, "", "", "");
    }

    public static AssistantStreamEvent reasoningUpdate(String reasoning, int chars) {
        return new AssistantStreamEvent("reasoning", "", chars, "", "", "", reasoning);
    }

    public static AssistantStreamEvent snapshot(String html, int chars) {
        return new AssistantStreamEvent("snapshot", html, chars, "", "", "", "");
    }

    public static AssistantStreamEvent done(String html, int chars, String model, String summary,
        String reasoning) {
        return new AssistantStreamEvent("done", html, chars, "", model, summary, reasoning);
    }

    public static AssistantStreamEvent done(String html, int chars, String model, String summary) {
        return done(html, chars, model, summary, "");
    }

    public static AssistantStreamEvent error(String message) {
        return new AssistantStreamEvent("error", "", 0, message, "", "", "");
    }
}