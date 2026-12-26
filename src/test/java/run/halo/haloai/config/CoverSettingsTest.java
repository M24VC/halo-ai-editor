package run.halo.haloai.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CoverSettingsTest {

    @Test
    void defaultsUseAiFoundationDefaultImageModelAndSafeSettings() {
        CoverSettings settings = CoverSettings.defaults().normalized();

        assertTrue(settings.isCoverEnabled());
        assertNull(settings.normalizedModelName());
        assertEquals("auto", settings.getDefaultStyle());
        assertEquals("16:9", settings.getDefaultAspectRatio());
        assertEquals(150, settings.getTimeoutSeconds());
        assertNull(settings.configurationError());
    }

    @Test
    void normalizesUnknownStyleAspectRatioAndClampsTimeout() {
        CoverSettings settings = new CoverSettings();
        settings.setEnabled(true);
        settings.setModelName("  cover-model  ");
        settings.setDefaultStyle("  PHOTOGRAPHY ");
        settings.setDefaultAspectRatio(" 4:3 ");
        settings.setTimeoutSeconds(9999);

        CoverSettings normalized = settings.normalized();

        assertEquals("cover-model", normalized.normalizedModelName());
        assertEquals("photography", normalized.getDefaultStyle());
        assertEquals("4:3", normalized.getDefaultAspectRatio());
        assertEquals(300, normalized.getTimeoutSeconds());

        settings.setDefaultStyle("unknown");
        settings.setDefaultAspectRatio("2:1");
        settings.setTimeoutSeconds(1);
        CoverSettings fallback = settings.normalized();
        assertEquals("auto", fallback.getDefaultStyle());
        assertEquals("16:9", fallback.getDefaultAspectRatio());
        assertEquals(30, fallback.getTimeoutSeconds());
    }

    @Test
    void disabledCoverGenerationExplainsWhyItIsUnavailable() {
        CoverSettings settings = CoverSettings.defaults();
        settings.setEnabled(false);

        CoverSettings normalized = settings.normalized();
        assertFalse(normalized.isCoverEnabled());
        assertTrue(normalized.configurationError().contains("停用"));
    }
}
