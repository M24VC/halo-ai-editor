package run.halo.haloai.service;

import java.time.Duration;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.aifoundation.AiModelService;
import run.halo.aifoundation.chat.GenerateTextRequest;
import run.halo.aifoundation.chat.GenerateTextResult;
import run.halo.aifoundation.chat.GenerationTimeouts;
import run.halo.aifoundation.chat.LanguageModel;
import run.halo.aifoundation.chat.LanguageModelCapabilities;
import run.halo.aifoundation.chat.ReasoningOptions;
import run.halo.aifoundation.chat.StreamTextResult;
import run.halo.aifoundation.exception.AiGenerationTimeoutException;
import run.halo.aifoundation.exception.DefaultModelNotConfiguredException;
import run.halo.aifoundation.exception.ModelDisabledException;
import run.halo.aifoundation.exception.ModelNotFoundException;
import run.halo.aifoundation.exception.ProviderApiException;
import run.halo.aifoundation.exception.ProviderDisabledException;
import run.halo.aifoundation.exception.StructuredOutputValidationException;
import run.halo.aifoundation.exception.UnsupportedModelCapabilityException;
import run.halo.aifoundation.part.PartType;
import run.halo.aifoundation.part.ReasoningPart;
import run.halo.aifoundation.part.TextStreamPart;
import run.halo.aifoundation.schema.OutputSpec;
import run.halo.app.plugin.extensionpoint.ExtensionGetter;
import run.halo.haloai.config.AiModelSettings;

/**
 * Calls language models managed by the official Halo AI Foundation plugin.
 *
 * <p>Halo plugin contexts are isolated, so the cross-plugin service is resolved through
 * {@link ExtensionGetter} instead of injecting {@link AiModelService} directly.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiFoundationLanguageModelClient implements LanguageModelClient {

    private static final int MAX_REASONING_CHARS = 8000;

    private final ExtensionGetter extensionGetter;

    @Override
    public Mono<ModelGenerationResult> generateText(AiModelSettings settings, String systemPrompt,
        String userPrompt, String scope) {
        Duration timeout = Duration.ofSeconds(settings.getTimeoutSeconds());

        return resolveModel(settings.normalizedModelName())
            .flatMap(model -> model.generateText(buildRequest(
                settings, model, systemPrompt, userPrompt, AiResponseSchema.outputSpec(scope), timeout
            )))
            .flatMap(result -> {
                if (result == null
                    || (!StringUtils.hasText(result.getText()) && result.getOutput() == null)) {
                    return Mono.error(new AiProviderException(502,
                        "AI 模型回傳了空白內容，請再試一次。"));
                }
                return Mono.just(new ModelGenerationResult(
                    result.getText(),
                    result.getOutput(),
                    reasoningText(result)
                ));
            })
            .timeout(timeout)
            .onErrorMap(TimeoutException.class, error -> new AiProviderException(504,
                "AI 服務回應逾時，請增加逾時秒數或改用較快的模型。"))
            .onErrorMap(AiGenerationTimeoutException.class, error -> new AiProviderException(504,
                "AI 服務回應逾時，請增加逾時秒數或改用較快的模型。"))
            .onErrorMap(DefaultModelNotConfiguredException.class, error -> new InvalidRequestException(
                "AI Foundation 尚未設定預設語言模型，請在 AI Foundation 中設定，或在外掛設定中選擇模型。"))
            .onErrorMap(ModelNotFoundException.class, error -> new InvalidRequestException(
                "找不到所選的 AI 模型，請在外掛設定中重新選擇模型。"))
            .onErrorMap(ModelDisabledException.class, error -> new InvalidRequestException(
                "所選的 AI 模型已停用，請在 AI Foundation 中啟用模型或改選其他模型。"))
            .onErrorMap(ProviderDisabledException.class, error -> new InvalidRequestException(
                "所選模型使用的供應商已停用，請在 AI Foundation 中啟用供應商。"))
            .onErrorMap(StructuredOutputValidationException.class, error -> new AiProviderException(502,
                "AI 模型沒有回傳符合格式的修改結果，請再試一次或改用其他語言模型。"))
            .onErrorMap(UnsupportedModelCapabilityException.class, error -> new InvalidRequestException(
                "所選的 AI 模型不支援目前需要的結構化輸出能力，請在 AI Foundation 改用其他語言模型。"))
            .onErrorMap(ProviderApiException.class, error -> new AiProviderException(502,
                "AI Foundation 呼叫供應商失敗，請檢查供應商設定、額度或稍後再試。"))
            .onErrorMap(
                error -> !(error instanceof AiProviderException)
                    && !(error instanceof InvalidRequestException),
                error -> {
                    log.warn("AI Foundation generation failed: {}", error.getClass().getSimpleName());
                    return new AiProviderException(502,
                        "AI Foundation 模型呼叫失敗，請檢查模型與供應商設定。");
                }
            );
    }

    @Override
    public Flux<LanguageStreamEvent> streamDocument(AiModelSettings settings, String systemPrompt,
        String userPrompt) {
        Duration timeout = Duration.ofSeconds(settings.getTimeoutSeconds());

        return resolveModel(settings.normalizedModelName())
            .flatMapMany(model -> {
                StreamTextResult stream = model.streamText(buildRequest(
                    settings, model, systemPrompt, userPrompt, OutputSpec.text(), timeout
                ));
                if (stream == null) {
                    return Flux.error(new AiProviderException(502,
                        "AI 模型沒有啟動串流輸出，請改用支援串流的模型。"));
                }
                return stream.fullStream()
                    .concatMap(AiFoundationLanguageModelClient::toLanguageStreamEvent)
                    .filter(event -> StringUtils.hasText(event.text()))
                    .timeout(timeout);
            })
            .onErrorMap(TimeoutException.class, error -> new AiProviderException(504,
                "AI 服務串流回應逾時，請增加逾時秒數或改用較快的模型。"))
            .onErrorMap(AiGenerationTimeoutException.class, error -> new AiProviderException(504,
                "AI 服務串流回應逾時，請增加逾時秒數或改用較快的模型。"))
            .onErrorMap(DefaultModelNotConfiguredException.class, error -> new InvalidRequestException(
                "AI Foundation 尚未設定預設語言模型，請在 AI Foundation 中設定，或在外掛設定中選擇模型。"))
            .onErrorMap(ModelNotFoundException.class, error -> new InvalidRequestException(
                "找不到所選的 AI 模型，請在外掛設定中重新選擇模型。"))
            .onErrorMap(ModelDisabledException.class, error -> new InvalidRequestException(
                "所選的 AI 模型已停用，請在 AI Foundation 中啟用模型或改選其他模型。"))
            .onErrorMap(ProviderDisabledException.class, error -> new InvalidRequestException(
                "所選模型使用的供應商已停用，請在 AI Foundation 中啟用供應商。"))
            .onErrorMap(UnsupportedModelCapabilityException.class, error -> new InvalidRequestException(
                "所選 AI 模型不支援串流輸出，請在 AI Foundation 改用支援串流的模型。"))
            .onErrorMap(ProviderApiException.class, error -> new AiProviderException(502,
                "AI Foundation 呼叫供應商失敗，請檢查供應商設定、額度或稍後再試。"))
            .onErrorMap(
                error -> !(error instanceof AiProviderException)
                    && !(error instanceof InvalidRequestException),
                error -> {
                    log.warn("AI Foundation streaming generation failed: {}",
                        error.getClass().getSimpleName());
                    return new AiProviderException(502,
                        "AI Foundation 模型串流失敗，請檢查模型與供應商設定。");
                }
            );
    }

    @Override
    public Mono<AiModelAvailability> check(String modelName) {
        String normalized = normalizeModelName(modelName);
        String label = normalized == null ? "AI Foundation 預設模型" : normalized;
        return resolveModel(normalized)
            .map(model -> new AiModelAvailability(true, label, ""))
            .onErrorResume(error -> Mono.just(new AiModelAvailability(
                false,
                label,
                availabilityReason(error)
            )));
    }

    private static GenerateTextRequest buildRequest(
        AiModelSettings settings,
        LanguageModel model,
        String systemPrompt,
        String userPrompt,
        OutputSpec output,
        Duration timeout
    ) {
        var builder = GenerateTextRequest.builder()
            .system(systemPrompt)
            .prompt(userPrompt)
            .output(output)
            .temperature(settings.getTemperature())
            .maxOutputTokens(settings.getMaxTokens())
            .maxRetries(1)
            .timeouts(GenerationTimeouts.total(timeout));
        if (supportsReasoning(model)) {
            builder.reasoning(ReasoningOptions.enabled());
        }
        return builder.build();
    }

    private static boolean supportsReasoning(LanguageModel model) {
        try {
            LanguageModelCapabilities capabilities = model.capabilities();
            return capabilities != null && capabilities.reasoningHistorySupported();
        } catch (RuntimeException error) {
            return false;
        }
    }

    private static Flux<LanguageStreamEvent> toLanguageStreamEvent(TextStreamPart part) {
        if (part == null || !StringUtils.hasText(part.getType())) {
            return Flux.empty();
        }
        String type = part.getType();
        if (PartType.ERROR.equals(type)) {
            return Flux.error(new AiProviderException(502,
                "AI 模型串流發生錯誤，請再試一次。"));
        }
        if (PartType.REASONING_DELTA.equals(type) && StringUtils.hasText(part.getDelta())) {
            return Flux.just(LanguageStreamEvent.reasoning(part.getDelta()));
        }
        if (PartType.TEXT_DELTA.equals(type) && StringUtils.hasText(part.getDelta())) {
            return Flux.just(LanguageStreamEvent.text(part.getDelta()));
        }
        return Flux.empty();
    }

    private static String reasoningText(GenerateTextResult result) {
        String reasoning = result.getReasoningText();
        if (!StringUtils.hasText(reasoning) && result.getReasoning() != null) {
            StringBuilder builder = new StringBuilder();
            for (ReasoningPart part : result.getReasoning()) {
                if (part != null && StringUtils.hasText(part.getText())) {
                    if (builder.length() > 0) {
                        builder.append('\n');
                    }
                    builder.append(part.getText().trim());
                }
            }
            reasoning = builder.toString();
        }
        return limitReasoning(reasoning == null ? "" : reasoning.trim());
    }

    private static String limitReasoning(String value) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        int codePoints = value.codePointCount(0, value.length());
        if (codePoints <= MAX_REASONING_CHARS) {
            return value;
        }
        int endIndex = value.offsetByCodePoints(0, MAX_REASONING_CHARS);
        return value.substring(0, endIndex) + "…";
    }

    private Mono<LanguageModel> resolveModel(String modelName) {
        return extensionGetter.getEnabledExtension(AiModelService.class)
            .switchIfEmpty(Mono.error(new InvalidRequestException(
                "AI Foundation 尚未啟用，請先安裝並啟用 AI Foundation 外掛。")))
            .flatMap(service -> service.languageModel(modelName))
            .switchIfEmpty(Mono.error(new InvalidRequestException(modelName == null
                ? "AI Foundation 尚未設定預設語言模型，請在 AI Foundation 中設定，或在外掛設定中選擇模型。"
                : "所選的語言模型在 AI Foundation 中不可用，請重新選擇模型。")));
    }

    private static String availabilityReason(Throwable error) {
        if (error instanceof InvalidRequestException) {
            return error.getMessage();
        }
        if (error instanceof DefaultModelNotConfiguredException) {
            return "AI Foundation 尚未設定預設語言模型，請在 AI Foundation 中設定，或在外掛設定中選擇模型。";
        }
        if (error instanceof ModelNotFoundException) {
            return "找不到所選的 AI 模型，請在外掛設定中重新選擇模型。";
        }
        if (error instanceof ModelDisabledException) {
            return "所選的 AI 模型已停用，請在 AI Foundation 中啟用模型或改選其他模型。";
        }
        if (error instanceof ProviderDisabledException) {
            return "所選模型使用的供應商已停用，請在 AI Foundation 中啟用供應商。";
        }
        return "AI Foundation 尚未就緒，請確認 AI Foundation 已啟用且已設定可用的語言模型。";
    }

    private static String normalizeModelName(String modelName) {
        return StringUtils.hasText(modelName) ? modelName.trim() : null;
    }
}