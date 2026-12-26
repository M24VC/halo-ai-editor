package run.halo.haloai.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;
import run.halo.haloai.config.AiSettingsService;
import run.halo.haloai.config.CoverSettings;
import run.halo.haloai.dto.CoverGenerateRequest;
import run.halo.haloai.dto.CoverGenerationResponse;

/**
 * Validates cover generation requests and coordinates AI Foundation image generation.
 */
@Component
@RequiredArgsConstructor
public class CoverImageService {

    static final int MAX_INSTRUCTION_CHARS = 1000;
    static final int MAX_TITLE_CHARS = 200;
    static final int MAX_EXCERPT_CHARS = 6000;
    static final int MAX_LOCALE_CHARS = 20;

    private final AiSettingsService settingsService;
    private final ImageGenerationClient imageClient;
    private final CoverPromptBuilder promptBuilder;

    public Mono<CoverGenerationResponse> generate(CoverGenerateRequest request) {
        return settingsService.fetch().flatMap(settings -> {
            CoverSettings cover = settings.cover();
            validateAndNormalize(request, cover);
            CoverPrompt prompt = promptBuilder.build(request, request.getStyle(), request.getAspectRatio());

            return imageClient.generateImage(cover, prompt.prompt(), prompt.negativePrompt(), request.getAspectRatio())
                .map(result -> new CoverGenerationResponse(
                    result.modelLabel(),
                    result.mediaType(),
                    result.filename(),
                    result.base64(),
                    result.url(),
                    prompt.prompt(),
                    request.getStyle(),
                    request.getAspectRatio(),
                    result.warnings()
                ));
        });
    }

    public Mono<AiModelAvailability> check(CoverSettings settings) {
        if (!settings.isCoverEnabled()) {
            return Mono.just(new AiModelAvailability(
                false,
                coverModelLabel(settings.normalizedModelName()),
                settings.configurationError()
            ));
        }
        return imageClient.check(settings);
    }

    static void validateAndNormalize(CoverGenerateRequest request, CoverSettings cover) {
        if (request == null) {
            throw new InvalidRequestException("請提供有效的封面圖生成請求。");
        }
        if (!cover.isCoverEnabled()) {
            throw new InvalidRequestException(cover.configurationError());
        }

        String instruction = trimToEmpty(request.getInstruction());
        if (codePointLength(instruction) > MAX_INSTRUCTION_CHARS) {
            throw new InvalidRequestException(
                "封面描述過長，請控制在 " + MAX_INSTRUCTION_CHARS + " 字元以內。");
        }
        request.setInstruction(instruction);

        String title = trimToEmpty(request.getTitle());
        if (codePointLength(title) > MAX_TITLE_CHARS) {
            throw new InvalidRequestException("文章標題過長，請縮短標題後再生成封面。");
        }
        request.setTitle(title);

        String excerpt = trimToEmpty(request.getExcerpt());
        if (codePointLength(excerpt) > MAX_EXCERPT_CHARS) {
            throw new InvalidRequestException("文章內容摘要過長，請縮短後再生成封面。");
        }
        request.setExcerpt(excerpt);

        String locale = trimToEmpty(request.getLocale());
        if (codePointLength(locale) > MAX_LOCALE_CHARS) {
            locale = "";
        }
        request.setLocale(locale);

        String requestedStyle = trimToEmpty(request.getStyle());
        request.setStyle(CoverSettings.normalizeStyle(
            requestedStyle.isEmpty() ? cover.getDefaultStyle() : requestedStyle
        ));

        String requestedAspectRatio = trimToEmpty(request.getAspectRatio());
        request.setAspectRatio(CoverSettings.normalizeAspectRatio(
            requestedAspectRatio.isEmpty() ? cover.getDefaultAspectRatio() : requestedAspectRatio
        ));

        if (instruction.isEmpty() && title.isEmpty() && excerpt.isEmpty()) {
            throw new InvalidRequestException(
                "文章目前沒有標題或內容，請先填寫文章，或直接描述想生成的封面畫面。");
        }
    }

    static String coverModelLabel(String modelName) {
        return modelName == null || modelName.isBlank()
            ? "AI Foundation 預設圖片模型"
            : modelName;
    }

    private static int codePointLength(String value) {
        return value.codePointCount(0, value.length());
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
