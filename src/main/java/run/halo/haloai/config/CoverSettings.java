package run.halo.haloai.config;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.Locale;
import java.util.Set;
import lombok.Data;
import org.springframework.util.StringUtils;

/**
 * Settings for cover image generation resolved through Halo AI Foundation.
 */
@Data
public class CoverSettings {

    private static final Set<String> STYLES = Set.of(
        "auto", "editorial", "minimal", "illustration", "photography", "tech"
    );
    private static final Set<String> ASPECT_RATIOS = Set.of(
        "16:9", "4:3", "1:1", "3:4", "21:9"
    );

    private Boolean enabled;
    private String modelName;
    private String defaultStyle;
    private String defaultAspectRatio;
    private Integer timeoutSeconds;

    public static CoverSettings defaults() {
        var settings = new CoverSettings();
        settings.setEnabled(true);
        settings.setModelName(null);
        settings.setDefaultStyle("auto");
        settings.setDefaultAspectRatio("16:9");
        settings.setTimeoutSeconds(150);
        return settings;
    }

    public CoverSettings normalized() {
        var normalized = new CoverSettings();
        normalized.setEnabled(enabled == null || enabled);
        normalized.setModelName(normalizeModelName(modelName));
        normalized.setDefaultStyle(normalizeStyle(defaultStyle));
        normalized.setDefaultAspectRatio(normalizeAspectRatio(defaultAspectRatio));
        normalized.setTimeoutSeconds(clamp(timeoutSeconds == null ? 150 : timeoutSeconds, 30, 300));
        return normalized;
    }

    @JsonIgnore
    public boolean isCoverEnabled() {
        return Boolean.TRUE.equals(enabled);
    }

    @JsonIgnore
    public String normalizedModelName() {
        return normalizeModelName(modelName);
    }

    @JsonIgnore
    public String configurationError() {
        if (!isCoverEnabled()) {
            return "封面圖生成已在設定中停用。";
        }
        return null;
    }

    public static String normalizeStyle(String value) {
        if (!StringUtils.hasText(value)) {
            return "auto";
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        return STYLES.contains(normalized) ? normalized : "auto";
    }

    public static String normalizeAspectRatio(String value) {
        if (!StringUtils.hasText(value)) {
            return "16:9";
        }
        String normalized = value.trim();
        return ASPECT_RATIOS.contains(normalized) ? normalized : "16:9";
    }

    private static String normalizeModelName(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
