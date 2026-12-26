package run.halo.haloai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import run.halo.aifoundation.AiModelService;
import run.halo.aifoundation.chat.GenerateTextRequest;
import run.halo.aifoundation.chat.GenerateTextResult;
import run.halo.aifoundation.chat.LanguageModel;
import run.halo.aifoundation.chat.LanguageModelCapabilities;
import run.halo.aifoundation.chat.ReasoningOptions;
import run.halo.aifoundation.exception.ModelNotFoundException;
import run.halo.aifoundation.schema.OutputType;
import run.halo.app.plugin.extensionpoint.ExtensionGetter;
import run.halo.haloai.config.AiModelSettings;

class AiFoundationLanguageModelClientTest {

    private ExtensionGetter extensionGetter;
    private AiModelService aiModelService;
    private LanguageModel languageModel;
    private AiFoundationLanguageModelClient client;

    @BeforeEach
    void setUp() {
        extensionGetter = mock(ExtensionGetter.class);
        aiModelService = mock(AiModelService.class);
        languageModel = mock(LanguageModel.class);
        client = new AiFoundationLanguageModelClient(extensionGetter);
    }

    @Test
    void generatesTextWithStructuredOutputAndProviderNeutralSettings() {
        when(extensionGetter.getEnabledExtension(AiModelService.class))
            .thenReturn(Mono.just(aiModelService));
        when(aiModelService.languageModel("model-resource"))
            .thenReturn(Mono.just(languageModel));
        when(languageModel.capabilities())
            .thenReturn(LanguageModelCapabilities.supportsReasoningHistory());
        when(languageModel.generateText(any(GenerateTextRequest.class)))
            .thenReturn(Mono.just(GenerateTextResult.builder()
                .text("{\"reply\":\"完成\"}")
                .output(Map.of("reply", "完成"))
                .reasoningText("先確認範圍，再提出修改")
                .build()));

        AiModelSettings settings = AiModelSettings.defaults();
        settings.setModelName("model-resource");
        settings.setTemperature(0.3);
        settings.setMaxTokens(1024);
        settings.setTimeoutSeconds(30);

        ModelGenerationResult result = client
            .generateText(settings.normalized(), "system", "user", "selection")
            .block(Duration.ofSeconds(5));

        assertNotNull(result);
        assertEquals("{\"reply\":\"完成\"}", result.text());
        assertEquals(Map.of("reply", "完成"), result.output());
        assertEquals("先確認範圍，再提出修改", result.reasoning());

        ArgumentCaptor<GenerateTextRequest> captor = ArgumentCaptor.forClass(GenerateTextRequest.class);
        verify(languageModel).generateText(captor.capture());
        GenerateTextRequest request = captor.getValue();
        assertEquals("system", request.getSystem());
        assertEquals("user", request.getPrompt());
        assertEquals(0.3, request.getTemperature());
        assertEquals(1024, request.getMaxOutputTokens());
        assertEquals(1, request.getMaxRetries());
        assertEquals(30L, request.getTimeouts().getTotalTimeout().getSeconds());
        assertNotNull(request.getOutput());
        assertEquals(OutputType.OBJECT, request.getOutput().getType());
        String schema = request.getOutput().getSchema().toString();
        assertNotNull(request.getReasoning());
        assertEquals(ReasoningOptions.Mode.ENABLED, request.getReasoning().getMode());
        assertTrue(schema.contains("replace_selection"));
        assertFalse(schema.contains("replace_document"));
    }

    @Test
    void checkReportsAiFoundationNotEnabled() {
        when(extensionGetter.getEnabledExtension(AiModelService.class)).thenReturn(Mono.empty());

        AiModelAvailability availability = client.check("model-resource").block(Duration.ofSeconds(5));

        assertNotNull(availability);
        assertFalse(availability.available());
        assertEquals("model-resource", availability.modelLabel());
        assertTrue(availability.reason().contains("尚未啟用"));
    }

    @Test
    void checkUsesDefaultModelLabelWhenModelNameIsBlank() {
        when(extensionGetter.getEnabledExtension(AiModelService.class))
            .thenReturn(Mono.just(aiModelService));
        when(aiModelService.languageModel(null)).thenReturn(Mono.just(languageModel));

        AiModelAvailability availability = client.check("  ").block(Duration.ofSeconds(5));

        assertNotNull(availability);
        assertTrue(availability.available());
        assertEquals("AI Foundation 預設模型", availability.modelLabel());
        assertEquals("", availability.reason());
    }

    @Test
    void mapsMissingModelToFriendlyRequestError() {
        when(extensionGetter.getEnabledExtension(AiModelService.class))
            .thenReturn(Mono.just(aiModelService));
        when(aiModelService.languageModel("missing"))
            .thenReturn(Mono.error(new ModelNotFoundException("missing")));

        AiModelSettings settings = AiModelSettings.defaults();
        settings.setModelName("missing");

        StepVerifier.create(client.generateText(settings.normalized(), "system", "user", "document"))
            .expectErrorSatisfies(error -> {
                InvalidRequestException requestError = assertInstanceOf(InvalidRequestException.class, error);
                assertTrue(requestError.getMessage().contains("找不到所選的 AI 模型"));
            })
            .verify(Duration.ofSeconds(5));
    }
}
