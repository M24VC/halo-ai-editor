package run.halo.haloai.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class AiModelSettingsTest {

    @Test
    void defaultsUseAiFoundationDefaultModelAndSafeGenerationSettings() {
        AiModelSettings settings = AiModelSettings.defaults().normalized();

        assertTrue(settings.isAiEnabled());
        assertNull(settings.normalizedModelName());
        assertEquals(0.4d, settings.getTemperature());
        assertEquals(4096, settings.getMaxTokens());
        assertEquals(90, settings.getTimeoutSeconds());
        assertNull(settings.configurationError());
    }

    @Test
    void normalizesBlankModelNameAndClampsNumbers() {
        AiModelSettings settings = new AiModelSettings();
        settings.setEnabled(true);
        settings.setModelName("  model-resource  ");
        settings.setTemperature(9d);
        settings.setMaxTokens(1);
        settings.setTimeoutSeconds(9999);

        AiModelSettings normalized = settings.normalized();

        assertEquals("model-resource", normalized.normalizedModelName());
        assertEquals(2d, normalized.getTemperature());
        assertEquals(256, normalized.getMaxTokens());
        assertEquals(300, normalized.getTimeoutSeconds());

        settings.setModelName("   ");
        assertNull(settings.normalized().normalizedModelName());
    }

    @Test
    void disabledPluginExplainsWhyItIsUnavailable() {
        AiModelSettings settings = AiModelSettings.defaults();
        settings.setEnabled(false);

        AiModelSettings normalized = settings.normalized();
        assertFalse(normalized.isAiEnabled());
        assertTrue(normalized.configurationError().contains("停用"));
    }
}
