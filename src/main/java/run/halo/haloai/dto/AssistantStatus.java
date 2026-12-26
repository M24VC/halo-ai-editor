package run.halo.haloai.dto;

/**
 * Safe runtime status shown in the sidebar. Secrets are never included.
 */
public record AssistantStatus(
    boolean enabled,
    boolean configured,
    String model,
    String provider,
    String reason,
    boolean allowFullDocumentEdit,
    int maxDocumentChars,
    int maxSelectionChars,
    boolean coverEnabled,
    boolean coverConfigured,
    String coverModel,
    String coverReason,
    String coverDefaultStyle,
    String coverDefaultAspectRatio
) {
}
