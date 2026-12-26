package run.halo.haloai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;
import run.halo.aifoundation.AiModelService;
import run.halo.aifoundation.chat.GenerateTextRequest;
import run.halo.aifoundation.chat.LanguageModel;
import run.halo.aifoundation.chat.LanguageModelCapabilities;
import run.halo.aifoundation.chat.ReasoningOptions;
import run.halo.aifoundation.chat.StreamTextResult;
import run.halo.aifoundation.part.TextStreamPart;
import run.halo.aifoundation.schema.OutputType;
import run.halo.app.plugin.extensionpoint.ExtensionGetter;
import run.halo.haloai.config.AiModelSettings;

class AiFoundationStreamingClientTest {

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
    void streamsReasoningAndHtmlDeltasWithoutStructuredOutput() {
        when(extensionGetter.getEnabledExtension(AiModelService.class))
            .thenReturn(Mono.just(aiModelService));
        when(aiModelService.languageModel("model-resource"))
            .thenReturn(Mono.just(languageModel));
        StreamTextResult stream = new StreamTextResult(
            Flux.just(
                TextStreamPart.reasoningDelta("reason-1", "先分析文章上下文", Map.of()),
                TextStreamPart.textDelta("text-1", "<p>第一段"),
                TextStreamPart.textDelta("text-2", "</p><p>第二段</p>")
            ),
            Flux.empty(),
            Flux.empty(),
            Flux.empty(),
            Mono.empty(),
            Mono.empty()
        );
        AtomicReference<GenerateTextRequest> seen = new AtomicReference<>();
        when(languageModel.streamText(any(GenerateTextRequest.class))).thenAnswer(invocation -> {
            seen.set(invocation.getArgument(0));
            return stream;
        });

        AiModelSettings settings = AiModelSettings.defaults();
        settings.setModelName("model-resource");

        StepVerifier.create(client.streamDocument(
                settings.normalized(), "system", "write an article"))
            .expectNextMatches(event -> event.type() == LanguageStreamEvent.Type.REASONING
                && event.text().equals("先分析文章上下文"))
            .expectNextMatches(event -> event.type() == LanguageStreamEvent.Type.TEXT
                && event.text().equals("<p>第一段"))
            .expectNextMatches(event -> event.type() == LanguageStreamEvent.Type.TEXT
                && event.text().equals("</p><p>第二段</p>"))
            .verifyComplete();

        assertEquals(OutputType.TEXT, seen.get().getOutput().getType());
        assertEquals("system", seen.get().getSystem());
        assertEquals("write an article", seen.get().getPrompt());
    }

    @Test
    void enablesReasoningWhenModelCapabilitiesSupportReasoningHistory() {
        when(extensionGetter.getEnabledExtension(AiModelService.class))
            .thenReturn(Mono.just(aiModelService));
        when(aiModelService.languageModel("model-resource"))
            .thenReturn(Mono.just(languageModel));
        when(languageModel.capabilities())
            .thenReturn(LanguageModelCapabilities.supportsReasoningHistory());
        when(languageModel.streamText(any(GenerateTextRequest.class)))
            .thenReturn(new StreamTextResult(
                Flux.empty(), Flux.empty(), Flux.empty(), Flux.empty(), Mono.empty(), Mono.empty()
            ));

        AiModelSettings settings = AiModelSettings.defaults();
        settings.setModelName("model-resource");

        StepVerifier.create(client.streamDocument(settings.normalized(), "system", "prompt"))
            .verifyComplete();

        ArgumentCaptor<GenerateTextRequest> captor = ArgumentCaptor.forClass(GenerateTextRequest.class);
        verify(languageModel).streamText(captor.capture());
        assertNotNull(captor.getValue().getReasoning());
        assertEquals(ReasoningOptions.Mode.ENABLED, captor.getValue().getReasoning().getMode());
    }
}