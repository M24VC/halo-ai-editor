package run.halo.haloai.config;

import lombok.Data;

/**
 * Settings that control editing behavior and context limits.
 */
@Data
public class BehaviorSettings {

    private String systemPrompt;
    private Integer maxDocumentChars;
    private Integer maxSelectionChars;
    private Boolean allowFullDocumentEdit;

    public static BehaviorSettings defaults() {
        var settings = new BehaviorSettings();
        settings.setSystemPrompt("");
        settings.setMaxDocumentChars(30000);
        settings.setMaxSelectionChars(8000);
        settings.setAllowFullDocumentEdit(true);
        return settings;
    }

    public BehaviorSettings normalized() {
        var normalized = new BehaviorSettings();
        normalized.setSystemPrompt(systemPrompt == null ? "" : systemPrompt.trim());
        normalized.setMaxDocumentChars(clamp(maxDocumentChars == null ? 30000 : maxDocumentChars, 1000, 200000));
        normalized.setMaxSelectionChars(clamp(maxSelectionChars == null ? 8000 : maxSelectionChars, 200, 50000));
        normalized.setAllowFullDocumentEdit(allowFullDocumentEdit == null || allowFullDocumentEdit);
        return normalized;
    }

    public boolean fullDocumentEditAllowed() {
        return Boolean.TRUE.equals(allowFullDocumentEdit);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
