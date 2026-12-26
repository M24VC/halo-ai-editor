package run.halo.haloai.service;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import reactor.core.publisher.Mono;
import run.halo.aifoundation.AiModelService;
import run.halo.aifoundation.chat.GenerationTimeouts;
import run.halo.aifoundation.exception.AiGenerationTimeoutException;
import run.halo.aifoundation.exception.DefaultModelNotConfiguredException;
import run.halo.aifoundation.exception.ImageGenerationException;
import run.halo.aifoundation.exception.IncompatibleModelTypeException;
import run.halo.aifoundation.exception.InvalidMediaContentException;
import run.halo.aifoundation.exception.MediaContentTooLargeException;
import run.halo.aifoundation.exception.ModelDisabledException;
import run.halo.aifoundation.exception.ModelNotFoundException;
import run.halo.aifoundation.exception.ProviderApiException;
import run.halo.aifoundation.exception.ProviderDisabledException;
import run.halo.aifoundation.exception.UnsupportedModelCapabilityException;
import run.halo.aifoundation.image.GenerateImageRequest;
import run.halo.aifoundation.image.ImageGenerationModel;
import run.halo.aifoundation.image.ImageResponseFormat;
import run.halo.aifoundation.image.ImageGenerationWarning;
import run.halo.aifoundation.media.GeneratedFile;
import run.halo.app.plugin.extensionpoint.ExtensionGetter;
import run.halo.haloai.config.CoverSettings;

/**
 * Calls image generation models managed by the official Halo AI Foundation plugin.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiFoundationImageModelClient implements ImageGenerationClient {

    static final int MAX_IMAGE_BYTES = 15 * 1024 * 1024;
    private static final Duration IMAGE_DOWNLOAD_TIMEOUT = Duration.ofSeconds(60);
    private static final java.net.http.HttpClient IMAGE_HTTP_CLIENT = java.net.http.HttpClient.newBuilder()
        .followRedirects(java.net.http.HttpClient.Redirect.NORMAL)
        .connectTimeout(Duration.ofSeconds(10))
        .build();
    static final String NEGATIVE_PROMPT =
        "text, letters, typography, numbers, logo, signature, watermark, blurry, low resolution, "
            + "deformed, cluttered, cropped subject";

    static String mergedNegativePrompt(String styleNegativePrompt) {
        if (!StringUtils.hasText(styleNegativePrompt)) {
            return NEGATIVE_PROMPT;
        }
        return NEGATIVE_PROMPT + ", " + styleNegativePrompt.trim();
    }

    private final ExtensionGetter extensionGetter;

    @Override
    public Mono<ImageGenerationResult> generateImage(CoverSettings settings, String prompt,
        String negativePrompt, String aspectRatio) {
        Duration timeout = Duration.ofSeconds(settings.getTimeoutSeconds());
        GenerateImageRequest request = GenerateImageRequest.builder()
            .prompt(prompt)
            .n(1)
            .aspectRatio(aspectRatio)
            .negativePrompt(mergedNegativePrompt(negativePrompt))
            .responseFormat(ImageResponseFormat.BASE64)
            .maxRetries(1)
            .timeouts(GenerationTimeouts.total(timeout))
            .metadata(Map.of("source", "halo-ai-editor-cover"))
            .build();

        return resolveModel(settings.normalizedModelName())
            .flatMap(model -> model.generateImage(request))
            .switchIfEmpty(Mono.error(new AiProviderException(502,
                "AI 模型沒有產生封面圖，請調整描述後再試一次。")))
            .flatMap(result -> normalizeResultAsync(result, modelLabel(settings.normalizedModelName())))
            .timeout(timeout)
            .onErrorMap(TimeoutException.class, error -> new AiProviderException(504,
                "封面圖生成逾時，請增加逾時秒數、改用較快的模型，或稍後再試。"))
            .onErrorMap(AiGenerationTimeoutException.class, error -> new AiProviderException(504,
                "封面圖生成逾時，請增加逾時秒數、改用較快的模型，或稍後再試。"))
            .onErrorMap(DefaultModelNotConfiguredException.class, error -> new InvalidRequestException(
                "AI Foundation 尚未設定預設圖片生成模型，請在 AI Foundation 中設定，或在外掛設定中選擇圖片生成模型。"))
            .onErrorMap(ModelNotFoundException.class, error -> new InvalidRequestException(
                "找不到所選的圖片生成模型，請在外掛設定中重新選擇模型。"))
            .onErrorMap(IncompatibleModelTypeException.class, error -> new InvalidRequestException(
                "所選模型不是圖片生成模型，請在外掛設定中重新選擇圖片生成模型。"))
            .onErrorMap(ModelDisabledException.class, error -> new InvalidRequestException(
                "所選的圖片生成模型已停用，請在 AI Foundation 中啟用模型或改選其他模型。"))
            .onErrorMap(ProviderDisabledException.class, error -> new InvalidRequestException(
                "所選圖片模型使用的供應商已停用，請在 AI Foundation 中啟用供應商。"))
            .onErrorMap(UnsupportedModelCapabilityException.class, error -> new InvalidRequestException(
                imageCapabilityMessage(error)))
            .onErrorMap(ImageGenerationException.class, error -> new AiProviderException(502,
                "AI 模型沒有產生可用的封面圖，請調整描述後再試一次。"))
            .onErrorMap(InvalidMediaContentException.class, error -> new AiProviderException(502,
                "AI 模型回傳的圖片格式無法使用，請再試一次或改用其他圖片模型。"))
            .onErrorMap(MediaContentTooLargeException.class, error -> new AiProviderException(502,
                "AI 模型回傳的圖片檔案過大，請改用其他圖片模型或降低尺寸。"))
            .onErrorMap(ProviderApiException.class, error -> new AiProviderException(502,
                "AI Foundation 呼叫圖片供應商失敗，請檢查供應商設定、額度或稍後再試。"))
            .onErrorMap(
                error -> !(error instanceof AiProviderException)
                    && !(error instanceof InvalidRequestException),
                error -> {
                    log.warn("AI Foundation image generation failed: {}",
                        error.getClass().getSimpleName());
                    return new AiProviderException(502,
                        "AI Foundation 圖片模型呼叫失敗，請檢查圖片模型與供應商設定。");
                }
            );
    }

    @Override
    public Mono<AiModelAvailability> check(CoverSettings settings) {
        String normalized = settings.normalizedModelName();
        String label = modelLabel(normalized);
        return resolveModel(normalized)
            .map(model -> new AiModelAvailability(true, label, ""))
            .onErrorResume(error -> Mono.just(new AiModelAvailability(
                false,
                label,
                availabilityReason(error)
            )));
    }

    private Mono<ImageGenerationModel> resolveModel(String modelName) {
        return extensionGetter.getEnabledExtension(AiModelService.class)
            .switchIfEmpty(Mono.error(new InvalidRequestException(
                "AI Foundation 尚未啟用，請先安裝並啟用 AI Foundation 外掛。")))
            .flatMap(service -> service.imageGenerationModel(modelName))
            .switchIfEmpty(Mono.error(new InvalidRequestException(modelName == null
                ? "AI Foundation 尚未設定預設圖片生成模型，請在 AI Foundation 中設定，或在外掛設定中選擇圖片生成模型。"
                : "所選的圖片生成模型在 AI Foundation 中不可用，請重新選擇模型。")));
    }

    private static Mono<ImageGenerationResult> normalizeResultAsync(
        run.halo.aifoundation.image.GenerateImageResult result, String modelLabel) {
        try {
            ImageGenerationResult normalized = normalizeResult(result, modelLabel);
            if (normalized.url() == null) {
                return Mono.just(normalized);
            }
            return downloadGeneratedImage(normalized);
        } catch (RuntimeException error) {
            return Mono.error(error);
        }
    }

    private static Mono<ImageGenerationResult> downloadGeneratedImage(ImageGenerationResult result) {
        return Mono.fromCallable(() -> {
            var request = java.net.http.HttpRequest.newBuilder(URI.create(result.url()))
                .timeout(IMAGE_DOWNLOAD_TIMEOUT)
                .header("Accept", "image/*")
                .GET()
                .build();
            var response = IMAGE_HTTP_CLIENT.send(
                request, java.net.http.HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new AiProviderException(502,
                    "AI 模型回傳的圖片網址無法下載，請再試一次或改用其他圖片模型。");
            }
            byte[] bytes = response.body();
            if (bytes == null || bytes.length == 0) {
                throw new AiProviderException(502, "AI 模型回傳了空白的圖片資料，請再試一次。");
            }
            if (bytes.length > MAX_IMAGE_BYTES) {
                throw new AiProviderException(502,
                    "AI 模型回傳的圖片超過 15 MB，請改用其他圖片模型或降低尺寸。");
            }
            String mediaType = response.headers().firstValue("Content-Type")
                .map(AiFoundationImageModelClient::normalizeMediaType)
                .orElse(result.mediaType());
            String filename = "halo-ai-cover-" + System.currentTimeMillis() + "." + extensionFor(mediaType);
            return new ImageGenerationResult(
                Base64.getEncoder().encodeToString(bytes),
                null,
                mediaType,
                filename,
                result.modelLabel(),
                result.warnings()
            );
        }).subscribeOn(reactor.core.scheduler.Schedulers.boundedElastic());
    }

    static ImageGenerationResult normalizeResult(
        run.halo.aifoundation.image.GenerateImageResult result, String modelLabel) {
        if (result == null) {
            throw new AiProviderException(502, "AI 模型沒有產生封面圖，請調整描述後再試一次。");
        }
        GeneratedFile file = result.getImage();
        if (file == null) {
            throw new AiProviderException(502, "AI 模型沒有產生封面圖，請調整描述後再試一次。");
        }

        String mediaType = normalizeMediaType(file.getMediaType());
        String base64 = null;
        String url = null;

        if (file.isBase64()) {
            base64 = normalizeBase64(file.getBase64());
        } else if (file.isUrl()) {
            url = normalizeUrl(file.getUrl());
        } else {
            throw new AiProviderException(502, "AI 模型沒有回傳可用的圖片資料，請再試一次。");
        }

        return new ImageGenerationResult(
            base64,
            url,
            mediaType,
            "halo-ai-cover-" + System.currentTimeMillis() + "." + extensionFor(mediaType),
            modelLabel,
            friendlyWarnings(result.getWarnings())
        );
    }

    private static String normalizeBase64(String value) {
        String normalized = value == null ? "" : value.trim();
        int comma = normalized.indexOf(',');
        if (normalized.regionMatches(true, 0, "data:", 0, 5) && comma > 0) {
            normalized = normalized.substring(comma + 1);
        }
        normalized = normalized.replaceAll("\\s+", "");
        if (normalized.isEmpty()) {
            throw new AiProviderException(502, "AI 模型回傳了空白的圖片資料，請再試一次。");
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(normalized);
        } catch (IllegalArgumentException error) {
            throw new AiProviderException(502, "AI 模型回傳的圖片資料格式錯誤，請再試一次。");
        }
        if (decoded.length == 0) {
            throw new AiProviderException(502, "AI 模型回傳了空白的圖片資料，請再試一次。");
        }
        if (decoded.length > MAX_IMAGE_BYTES) {
            throw new AiProviderException(502,
                "AI 模型回傳的圖片超過 15 MB，請改用其他圖片模型或降低尺寸。");
        }
        return Base64.getEncoder().encodeToString(decoded);
    }

    private static String normalizeUrl(String value) {
        String normalized = value == null ? "" : value.trim();
        try {
            URI uri = URI.create(normalized);
            String scheme = uri.getScheme();
            if (uri.getHost() == null
                || (!"https".equalsIgnoreCase(scheme) && !"http".equalsIgnoreCase(scheme))) {
                throw new IllegalArgumentException("unsupported image URL");
            }
            return uri.toString();
        } catch (IllegalArgumentException error) {
            throw new AiProviderException(502, "AI 模型回傳的圖片網址無效，請再試一次。");
        }
    }

    private static String normalizeMediaType(String value) {
        String normalized = StringUtils.hasText(value)
            ? value.trim().toLowerCase(Locale.ROOT)
            : "image/png";
        int semicolon = normalized.indexOf(';');
        if (semicolon >= 0) {
            normalized = normalized.substring(0, semicolon).trim();
        }
        if ("image/jpg".equals(normalized)) {
            normalized = "image/jpeg";
        }
        if (!List.of("image/png", "image/jpeg", "image/webp", "image/gif").contains(normalized)) {
            throw new AiProviderException(502,
                "AI 模型回傳了不支援的圖片格式，請改用其他圖片模型或再試一次。");
        }
        return normalized;
    }

    private static String extensionFor(String mediaType) {
        return switch (mediaType) {
            case "image/jpeg" -> "jpg";
            case "image/webp" -> "webp";
            case "image/gif" -> "gif";
            default -> "png";
        };
    }

    private static List<String> friendlyWarnings(List<ImageGenerationWarning> warnings) {
        if (warnings == null || warnings.isEmpty()) {
            return List.of();
        }
        var friendly = new ArrayList<String>();
        for (ImageGenerationWarning warning : warnings) {
            if (warning == null) {
                continue;
            }
            String code = warning.getCode() == null ? "" : warning.getCode();
            if (code.contains("size") || code.contains("aspect")) {
                friendly.add("此模型未支援指定的圖片比例，已由 AI Foundation 自動調整。");
            } else if (code.contains("negative")) {
                friendly.add("此模型未支援負向提示詞，已自動忽略。");
            } else if (code.contains("seed")) {
                friendly.add("此模型未支援固定種子碼，已自動忽略。");
            }
        }
        return friendly.stream().distinct().toList();
    }

    private static String imageCapabilityMessage(UnsupportedModelCapabilityException error) {
        String path = error.getCapabilityPath() == null ? "" : error.getCapabilityPath();
        if (path.startsWith("imageGeneration.textToImage")) {
            return "所選模型不支援文字生成圖片，請在 AI Foundation 改用其他圖片生成模型。";
        }
        return "所選圖片模型不支援目前需要的圖片生成能力，請在 AI Foundation 改用其他圖片生成模型。";
    }

    private static String availabilityReason(Throwable error) {
        if (error instanceof InvalidRequestException) {
            return error.getMessage();
        }
        if (error instanceof DefaultModelNotConfiguredException) {
            return "AI Foundation 尚未設定預設圖片生成模型，請在 AI Foundation 中設定，或在外掛設定中選擇圖片生成模型。";
        }
        if (error instanceof ModelNotFoundException) {
            return "找不到所選的圖片生成模型，請在外掛設定中重新選擇模型。";
        }
        if (error instanceof IncompatibleModelTypeException) {
            return "所選模型不是圖片生成模型，請在外掛設定中重新選擇圖片生成模型。";
        }
        if (error instanceof ModelDisabledException) {
            return "所選的圖片生成模型已停用，請在 AI Foundation 中啟用模型或改選其他模型。";
        }
        if (error instanceof ProviderDisabledException) {
            return "所選圖片模型使用的供應商已停用，請在 AI Foundation 中啟用供應商。";
        }
        return "AI Foundation 尚未就緒，請確認已啟用並設定可用的圖片生成模型。";
    }

    private static String modelLabel(String modelName) {
        return modelName == null || modelName.isBlank()
            ? "AI Foundation 預設圖片模型"
            : modelName;
    }
}






