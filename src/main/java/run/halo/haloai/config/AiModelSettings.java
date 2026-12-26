package run.halo.haloai.config;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import org.springframework.util.StringUtils;

/**
 * Settings for the language model resolved through Halo AI Foundation.
 */
@Data
public class AiModelSettings {

    private Boolean enabled;
    private String modelName;
    private Double temperature;
    private Integer maxTokens;
    private Integer timeoutSeconds;

    public static AiModelSettings defaults() {
        var settings = new AiModelSettings();
        settings.setEnabled(true);
        settings.setModelName(null);
        settings.setTemperature(0.4d);
        settings.setMaxTokens(4096);
        settings.setTimeoutSeconds(90);
        return settings;
    }

    public AiModelSettings normalized() {
        var normalized = new AiModelSettings();
        normalized.setEnabled(enabled == null || enabled);
        normalized.setModelName(normalizeModelName(modelName));
        normalized.setTemperature(clamp(temperature == null ? 0.4d : temperature, 0d, 2d));
        normalized.setMaxTokens(clamp(maxTokens == null ? 4096 : maxTokens, 256, 32768));
        normalized.setTimeoutSeconds(clamp(timeoutSeconds == null ? 90 : timeoutSeconds, 10, 300));
        return normalized;
    }

    @JsonIgnore
    public boolean isAiEnabled() {
        return Boolean.TRUE.equals(enabled);
    }

    @JsonIgnore
    public String normalizedModelName() {
        return normalizeModelName(modelName);
    }

    @JsonIgnore
    public String configurationError() {
        if (!isAiEnabled()) {
            return "AI 編輯助手已在設定中停用。";
        }
        return null;
    }

    private static String normalizeModelName(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
