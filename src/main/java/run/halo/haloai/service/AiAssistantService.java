package run.halo.haloai.service;

import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.haloai.config.AiModelSettings;
import run.halo.haloai.config.AiSettings;
import run.halo.haloai.config.AiSettingsService;
import run.halo.haloai.config.BehaviorSettings;
import run.halo.haloai.config.CoverSettings;
import run.halo.haloai.dto.AssistantChatRequest;
import run.halo.haloai.dto.AssistantChatResponse;
import run.halo.haloai.dto.AssistantStatus;

/**
 * Coordinates validation, prompting, AI Foundation invocation, and response parsing.
 */
@Component
@RequiredArgsConstructor
public class AiAssistantService {

    static final int MAX_INSTRUCTION_CHARS = 4000;

    private final AiSettingsService settingsService;
    private final LanguageModelClient client;
    private final AiPromptBuilder promptBuilder;
    private final AiResponseParser responseParser;
    private final CoverImageService coverImageService;

    public Mono<AssistantStatus> status() {
        return settingsService.fetch().flatMap(settings -> {
            AiModelSettings ai = settings.ai();
            BehaviorSettings behavior = settings.behavior();
            CoverSettings cover = settings.cover();

            Mono<AiModelAvailability> languageAvailability = ai.isAiEnabled()
                ? client.check(ai.normalizedModelName())
                : Mono.just(new AiModelAvailability(
                    false,
                    modelLabel(ai.normalizedModelName()),
                    "AI 編輯助手已在設定中停用。"
                ));

            return Mono.zip(languageAvailability, coverImageService.check(cover))
                .map(tuple -> {
                    AiModelAvailability language = tuple.getT1();
                    AiModelAvailability coverAvailability = tuple.getT2();
                    return new AssistantStatus(
                        ai.isAiEnabled(),
                        ai.isAiEnabled() && language.available(),
                        language.modelLabel(),
                        "AI Foundation",
                        ai.isAiEnabled() ? (language.available() ? "" : language.reason())
                            : "AI 編輯助手已在設定中停用。",
                        behavior.fullDocumentEditAllowed(),
                        behavior.getMaxDocumentChars(),
                        behavior.getMaxSelectionChars(),
                        cover.isCoverEnabled(),
                        cover.isCoverEnabled() && coverAvailability.available(),
                        coverAvailability.modelLabel(),
                        cover.isCoverEnabled()
                            ? (coverAvailability.available() ? "" : coverAvailability.reason())
                            : cover.configurationError(),
                        cover.getDefaultStyle(),
                        cover.getDefaultAspectRatio()
                    );
                });
        });
    }

    public Mono<AssistantChatResponse> chat(AssistantChatRequest request) {
        return settingsService.fetch().flatMap(settings -> {
            validateAndNormalize(request, settings);
            AiModelSettings ai = settings.ai();
            BehaviorSettings behavior = settings.behavior();

            String systemPrompt = promptBuilder.systemPrompt(behavior);
            String userPrompt = promptBuilder.userPrompt(request, behavior);
            String scope = request.getScope();

            return client.generateText(ai, systemPrompt, userPrompt, scope)
                .map(generation -> {
                    ParsedAiResponse parsed = responseParser.parse(generation, scope);
                    return new AssistantChatResponse(
                        parsed.reply(),
                        parsed.action(),
                        parsed.replacementHtml(),
                        parsed.summary(),
                        modelLabel(ai.normalizedModelName()),
                        generation.reasoning()
                    );
                });
        });
    }

    /**
     * Streams an entire document as sanitized HTML snapshots. An empty document is valid here:
     * this is the "write from scratch" path used by the sidebar.
     */
    public Flux<LanguageStreamEvent> streamDocument(AssistantChatRequest request) {
        return settingsService.fetch().flatMapMany(settings -> {
            validateStreamRequest(request, settings);
            AiModelSettings ai = settings.ai();
            BehaviorSettings behavior = settings.behavior();
            boolean selection = "selection".equals(request.getScope());
            String systemPrompt = selection
                ? promptBuilder.streamSelectionSystemPrompt(behavior)
                : promptBuilder.streamDocumentSystemPrompt(behavior);
            String userPrompt = selection
                ? promptBuilder.streamSelectionUserPrompt(request, behavior)
                : promptBuilder.streamDocumentUserPrompt(request, behavior);
            return client.streamDocument(ai, systemPrompt, userPrompt);
        });
    }

    static void validateStreamDocumentRequest(AssistantChatRequest request, AiSettings settings) {
        if (request == null) {
            throw new InvalidRequestException("請提供有效的請求內容。");
        }
        request.setScope("document");
        validateStreamRequest(request, settings);
    }

    static void validateStreamRequest(AssistantChatRequest request, AiSettings settings) {
        if (request == null) {
            throw new InvalidRequestException("請提供有效的請求內容。");
        }
        String instruction = trimToEmpty(request.getInstruction());
        if (instruction.isEmpty()) {
            throw new InvalidRequestException("請輸入要 AI 撰寫或修改的指示。");
        }
        if (codePointLength(instruction) > MAX_INSTRUCTION_CHARS) {
            throw new InvalidRequestException("指示內容過長，請控制在 " + MAX_INSTRUCTION_CHARS + " 字元以內。");
        }
        request.setInstruction(instruction);

        String rawScope = trimToEmpty(request.getScope()).toLowerCase(Locale.ROOT);
        if (rawScope.isEmpty()) {
            rawScope = "document";
        }
        if (!"selection".equals(rawScope) && !"document".equals(rawScope)) {
            throw new InvalidRequestException("不支援的編輯範圍，只允許 selection 或 document。");
        }
        request.setScope(rawScope);

        AiModelSettings ai = settings.ai();
        if (!ai.isAiEnabled()) {
            throw new InvalidRequestException(ai.configurationError());
        }

        BehaviorSettings behavior = settings.behavior();
        if ("document".equals(rawScope)) {
            if (!behavior.fullDocumentEditAllowed()) {
                throw new InvalidRequestException("全文編輯已在設定中停用，請先選取文章中的段落再送出。");
            }
            String documentHtml = trimToEmpty(request.getDocumentHtml());
            if (codePointLength(documentHtml) > behavior.getMaxDocumentChars()) {
                throw new InvalidRequestException(
                    "文章全文超過目前設定的 " + behavior.getMaxDocumentChars()
                        + " 字元上限，請先選取要修改的段落，或請管理員調高「全文最大字元數」。"
                );
            }
            request.setDocumentHtml(documentHtml);
            request.setSelectionText("");
            request.setSelectionHtml("");
            request.setSelectionKind("");
        } else {
            String selectionText = trimToEmpty(request.getSelectionText());
            String selectionHtml = trimToEmpty(request.getSelectionHtml());
            if (selectionText.isEmpty() && selectionHtml.isEmpty()) {
                throw new InvalidRequestException("目前沒有選取任何內容，請先在文章中選取要交給 AI 的段落。");
            }
            if (codePointLength(selectionText) > behavior.getMaxSelectionChars()) {
                throw new InvalidRequestException(
                    "選取內容超過目前設定的 " + behavior.getMaxSelectionChars()
                        + " 字元上限，請縮小選取範圍或分次處理。"
                );
            }
            if (codePointLength(selectionHtml) > behavior.getMaxSelectionChars() * 6 + 2000) {
                throw new InvalidRequestException("選取內容的 HTML 過大，請縮小選取範圍或分次處理。");
            }
            request.setSelectionText(selectionText);
            request.setSelectionHtml(selectionHtml);
            request.setSelectionKind("inline".equalsIgnoreCase(request.getSelectionKind()) ? "inline" : "blocks");
            request.setDocumentHtml("");
        }

        request.setTitle(trimToEmpty(request.getTitle()));
        request.setLocale(trimToEmpty(request.getLocale()));
        request.setDocumentContext(trimToEmpty(request.getDocumentContext()));
    }
    static void validateAndNormalize(AssistantChatRequest request, AiSettings settings) {
        if (request == null) {
            throw new InvalidRequestException("請提供有效的請求內容。");
        }
        String instruction = trimToEmpty(request.getInstruction());
        if (instruction.isEmpty()) {
            throw new InvalidRequestException("請輸入要 AI 協助的指示。");
        }
        if (codePointLength(instruction) > MAX_INSTRUCTION_CHARS) {
            throw new InvalidRequestException("指示內容過長，請控制在 " + MAX_INSTRUCTION_CHARS + " 字元以內。");
        }
        request.setInstruction(instruction);

        String rawScope = trimToEmpty(request.getScope()).toLowerCase(Locale.ROOT);
        if (rawScope.isEmpty()) {
            rawScope = "document";
        }
        if (!"selection".equals(rawScope) && !"document".equals(rawScope)) {
            throw new InvalidRequestException("不支援的編輯範圍，只允許 selection 或 document。");
        }
        request.setScope(rawScope);

        AiModelSettings ai = settings.ai();
        if (!ai.isAiEnabled()) {
            throw new InvalidRequestException(ai.configurationError());
        }

        BehaviorSettings behavior = settings.behavior();
        if ("document".equals(rawScope)) {
            if (!behavior.fullDocumentEditAllowed()) {
                throw new InvalidRequestException("全文編輯已在設定中停用，請先選取文章中的段落再送出。");
            }
            String documentHtml = trimToEmpty(request.getDocumentHtml());
            if (documentHtml.isEmpty()) {
                throw new InvalidRequestException("文章目前是空的，請先輸入內容或選取段落。");
            }
            if (codePointLength(documentHtml) > behavior.getMaxDocumentChars()) {
                throw new InvalidRequestException(
                    "文章全文超過目前設定的 " + behavior.getMaxDocumentChars()
                        + " 字元上限，請先選取要修改的段落，或請管理員調高「全文最大字元數」。"
                );
            }
            request.setDocumentHtml(documentHtml);
            request.setSelectionText("");
            request.setSelectionHtml("");
            request.setSelectionKind("");
        } else {
            String selectionText = trimToEmpty(request.getSelectionText());
            String selectionHtml = trimToEmpty(request.getSelectionHtml());
            if (selectionText.isEmpty() && selectionHtml.isEmpty()) {
                throw new InvalidRequestException("目前沒有選取任何內容，請先在文章中選取要交給 AI 的段落。");
            }
            if (codePointLength(selectionText) > behavior.getMaxSelectionChars()) {
                throw new InvalidRequestException(
                    "選取內容超過目前設定的 " + behavior.getMaxSelectionChars()
                        + " 字元上限，請縮小選取範圍或分次處理。"
                );
            }
            if (codePointLength(selectionHtml) > behavior.getMaxSelectionChars() * 6 + 2000) {
                throw new InvalidRequestException("選取內容的 HTML 過大，請縮小選取範圍或分次處理。");
            }
            request.setSelectionText(selectionText);
            request.setSelectionHtml(selectionHtml);
            request.setSelectionKind("inline".equalsIgnoreCase(request.getSelectionKind()) ? "inline" : "blocks");
            request.setDocumentHtml("");
        }

        request.setTitle(trimToEmpty(request.getTitle()));
        request.setLocale(trimToEmpty(request.getLocale()));
        request.setDocumentContext(trimToEmpty(request.getDocumentContext()));
    }

    static String modelLabel(String modelName) {
        return modelName == null || modelName.isBlank() ? "AI Foundation 預設模型" : modelName;
    }

    private static int codePointLength(String value) {
        return value.codePointCount(0, value.length());
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}


