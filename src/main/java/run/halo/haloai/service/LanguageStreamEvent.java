package run.halo.haloai.service;

/**
 * One incremental event emitted by a language model stream.
 */
public record LanguageStreamEvent(Type type, String text) {

    public enum Type {
        REASONING,
        TEXT
    }

    public static LanguageStreamEvent reasoning(String text) {
        return new LanguageStreamEvent(Type.REASONING, text == null ? "" : text);
    }

    public static LanguageStreamEvent text(String text) {
        return new LanguageStreamEvent(Type.TEXT, text == null ? "" : text);
    }
}