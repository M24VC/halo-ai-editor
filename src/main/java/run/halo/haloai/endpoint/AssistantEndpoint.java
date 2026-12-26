package run.halo.haloai.endpoint;



import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ServerWebInputException;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import run.halo.app.core.extension.endpoint.CustomEndpoint;
import run.halo.app.extension.GroupVersion;
import run.halo.haloai.dto.AssistantChatRequest;
import run.halo.haloai.dto.AssistantStatus;
import run.halo.haloai.dto.AssistantStreamEvent;
import run.halo.haloai.dto.CoverGenerateRequest;
import run.halo.haloai.service.AiAssistantService;
import run.halo.haloai.service.AiProviderException;
import run.halo.haloai.service.CoverImageService;
import run.halo.haloai.service.HtmlSanitizer;
import run.halo.haloai.service.InvalidRequestException;
import run.halo.haloai.service.LanguageStreamEvent;
import run.halo.haloai.service.StreamingHtmlFormatter;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Console API used by the editor sidebar. Model calls are delegated to AI Foundation.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AssistantEndpoint implements CustomEndpoint {

    static final String API_GROUP = "console.api.halo-ai-editor.halo.run";
    static final String API_VERSION = "v1alpha1";
    private static final int MAX_REASONING_CHARS = 8000;

    private final AiAssistantService assistantService;
    private final CoverImageService coverImageService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public RouterFunction<ServerResponse> endpoint() {
        return RouterFunctions.route()
            .GET("assistant/-/status", this::getStatus)
            .POST("assistant/-/chat", this::chat)
            .POST("assistant/-/stream", this::streamDocument)
            .POST("cover/-/generate", this::generateCover)
            .build();
    }

    @Override
    public GroupVersion groupVersion() {
        return GroupVersion.parseAPIVersion(API_GROUP + "/" + API_VERSION);
    }

    Mono<ServerResponse> getStatus(ServerRequest request) {
        return assistantService.status()
            .flatMap(status -> json(HttpStatus.OK, status))
            .onErrorResume(error -> {
                log.warn("Failed to read AI assistant status.", error);
                return error(HttpStatus.INTERNAL_SERVER_ERROR, "無法讀取 AI 設定狀態，請稍後再試。");
            });
    }

    Mono<ServerResponse> chat(ServerRequest request) {
        return respond(request.bodyToMono(AssistantChatRequest.class)
            .switchIfEmpty(Mono.error(new InvalidRequestException("請提供有效的請求內容。")))
            .flatMap(assistantService::chat));
    }

    Mono<ServerResponse> streamDocument(ServerRequest request) {
        Mono<Flux<LanguageStreamEvent>> validatedStream = request.bodyToMono(AssistantChatRequest.class)
            .switchIfEmpty(Mono.error(new InvalidRequestException("請提供有效的請求內容。")))
            .map(assistantService::streamDocument);
        return asStreamResponse(validatedStream);
    }

    Mono<ServerResponse> generateCover(ServerRequest request) {
        return respond(request.bodyToMono(CoverGenerateRequest.class)
            .switchIfEmpty(Mono.error(new InvalidRequestException("請提供有效的封面圖生成請求。")))
            .flatMap(coverImageService::generate));
    }

    private Mono<ServerResponse> asStreamResponse(Mono<Flux<LanguageStreamEvent>> streamSource) {
        return Mono.defer(() -> {
            StreamingHtmlFormatter formatter = new StreamingHtmlFormatter();
            StringBuilder reasoning = new StringBuilder();
            AtomicBoolean firstReasoning = new AtomicBoolean(true);
            AtomicBoolean firstText = new AtomicBoolean(true);

            Flux<AssistantStreamEvent> contentEvents = streamSource
                .flatMapMany(Flux::from)
                .concatMap(event -> {
                    List<AssistantStreamEvent> output = new ArrayList<>();
                    if (event.type() == LanguageStreamEvent.Type.REASONING) {
                        if (!StringUtils.hasText(event.text())) {
                            return Flux.empty();
                        }
                        appendLimitedReasoning(reasoning, event.text());
                        if (firstReasoning.getAndSet(false)) {
                            output.add(AssistantStreamEvent.status("模型正在思考與規劃修改"));
                        }
                        output.add(AssistantStreamEvent.reasoningUpdate(
                            reasoning.toString(), reasoning.length()));
                        return Flux.fromIterable(output);
                    }

                    String html = formatter.accept(event.text());
                    if (!HtmlSanitizer.hasVisibleContent(html)) {
                        return Flux.empty();
                    }
                    if (firstText.getAndSet(false)) {
                        output.add(AssistantStreamEvent.status("正在產生文章內容並即時寫入"));
                    }
                    output.add(AssistantStreamEvent.snapshot(html, HtmlSanitizer.textLength(html)));
                    return Flux.fromIterable(output);
                });

            Flux<AssistantStreamEvent> events = Flux.concat(
                Mono.just(AssistantStreamEvent.status("正在理解指示並讀取文章上下文")),
                contentEvents,
                Mono.fromSupplier(() -> {
                    String finalHtml = formatter.finish();
                    if (!HtmlSanitizer.hasVisibleContent(finalHtml)) {
                        return AssistantStreamEvent.error("AI 模型沒有產生可用的文章內容，請再試一次。");
                    }
                    return AssistantStreamEvent.done(
                        finalHtml,
                        formatter.textChars(),
                        "",
                        "",
                        reasoning.toString()
                    );
                })
            );
            Flux<DataBuffer> body = events
                .map(this::encodeEvent)
                .onErrorResume(error -> Mono.just(encodeEvent(
                    AssistantStreamEvent.error(streamErrorMessage(error))
                )))
                .map(text -> new org.springframework.core.io.buffer.DefaultDataBufferFactory()
                    .wrap(text.getBytes(StandardCharsets.UTF_8)));

            return ServerResponse.ok()
                .contentType(new MediaType("text", "event-stream", StandardCharsets.UTF_8))
                .header("Cache-Control", "no-cache")
                .header("X-Accel-Buffering", "no")
                .body(body, DataBuffer.class);
        });
    }

    private static void appendLimitedReasoning(StringBuilder target, String delta) {
        if (!StringUtils.hasText(delta) || target.length() >= MAX_REASONING_CHARS) {
            return;
        }
        int remaining = MAX_REASONING_CHARS - target.length();
        target.append(delta.length() <= remaining ? delta : delta.substring(0, remaining));
    }

    private String encodeEvent(AssistantStreamEvent event) {
        try {
            return "data: " + objectMapper.writeValueAsString(event) + "\n\n";
        } catch (Exception error) {
            log.warn("Failed to serialize streaming AI event.", error);
            return "data: {\"type\":\"error\",\"message\":\"串流回應格式錯誤。\"}\n\n";
        }
    }

    private static String streamErrorMessage(Throwable error) {
        if (error instanceof InvalidRequestException
            || error instanceof AiProviderException) {
            return error.getMessage();
        }
        if (error instanceof ServerWebInputException) {
            return "請求格式錯誤，請重新整理頁面後再試。";
        }
        return "AI 串流中斷，請稍後再試。";
    }

    private Mono<ServerResponse> respond(Mono<?> body) {
        return body.flatMap(value -> json(HttpStatus.OK, value))
            .onErrorResume(InvalidRequestException.class,
                error -> error(HttpStatus.BAD_REQUEST, error.getMessage()))
            .onErrorResume(ServerWebInputException.class,
                error -> error(HttpStatus.BAD_REQUEST, "請求格式錯誤，請重新整理頁面後再試。"))
            .onErrorResume(AiProviderException.class, error -> {
                log.warn("AI provider request failed with mapped status {}.", error.getStatus());
                return error(resolveStatus(error.getStatus()), error.getMessage());
            })
            .onErrorResume(error -> {
                log.error("Unexpected AI assistant error.", error);
                return error(HttpStatus.INTERNAL_SERVER_ERROR, "AI 編輯助手發生未預期的錯誤，請稍後再試。");
            });
    }

    private static Mono<ServerResponse> json(HttpStatus status, Object body) {
        return ServerResponse.status(status)
            .contentType(MediaType.APPLICATION_JSON)
            .bodyValue(body);
    }

    private static Mono<ServerResponse> error(HttpStatus status, String message) {
        return json(status, Map.of("error", message == null || message.isBlank()
            ? "請求失敗，請稍後再試。"
            : message));
    }

    private static HttpStatus resolveStatus(int status) {
        HttpStatus resolved = HttpStatus.resolve(status);
        return resolved == null ? HttpStatus.BAD_GATEWAY : resolved;
    }
}









