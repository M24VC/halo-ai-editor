package run.halo.haloai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Mono;
import run.halo.haloai.config.AiModelSettings;
import run.halo.haloai.config.AiSettings;
import run.halo.haloai.config.AiSettingsService;
import run.halo.haloai.config.BehaviorSettings;
import run.halo.haloai.config.CoverSettings;
import run.halo.haloai.dto.AssistantChatRequest;
import run.halo.haloai.dto.AssistantChatResponse;
import run.halo.haloai.dto.AssistantStatus;
import run.halo.haloai.dto.ChatTurn;

class AiAssistantServiceTest {

    @Test
    void normalizesScopeAndAcceptsSelectionWhenFullDocumentEditIsDisabled() {
        BehaviorSettings behavior = BehaviorSettings.defaults();
        behavior.setAllowFullDocumentEdit(false);
        behavior.setMaxSelectionChars(1000);
        AiSettings settings = new AiSettings(AiModelSettings.defaults().normalized(), behavior.normalized());
        AssistantChatRequest request = new AssistantChatRequest();
        request.setInstruction("  請潤飾  ");
        request.setScope("selection");
        request.setSelectionText("一段文字");
        request.setSelectionHtml("<p>一段文字</p>");
        request.setSelectionKind("inline");

        AiAssistantService.validateAndNormalize(request, settings);

        assertEquals("請潤飾", request.getInstruction());
        assertEquals("selection", request.getScope());
        assertEquals("inline", request.getSelectionKind());
        assertEquals("", request.getDocumentHtml());
    }

    @Test
    void rejectsFullDocumentWhenDisabledOrTooLarge() {
        BehaviorSettings behavior = BehaviorSettings.defaults();
        behavior.setAllowFullDocumentEdit(false);
        AiSettings disabledSettings = new AiSettings(AiModelSettings.defaults().normalized(), behavior.normalized());
        AssistantChatRequest disabledRequest = new AssistantChatRequest();
        disabledRequest.setInstruction("請改寫全文");
        disabledRequest.setScope("document");
        disabledRequest.setDocumentHtml("<p>文章</p>");

        InvalidRequestException disabled = assertThrows(InvalidRequestException.class,
            () -> AiAssistantService.validateAndNormalize(disabledRequest, disabledSettings));
        assertTrue(disabled.getMessage().contains("停用"));

        BehaviorSettings smallLimit = BehaviorSettings.defaults();
        smallLimit.setMaxDocumentChars(1000);
        AiSettings limitedSettings = new AiSettings(AiModelSettings.defaults().normalized(), smallLimit.normalized());
        AssistantChatRequest tooLarge = new AssistantChatRequest();
        tooLarge.setInstruction("請改寫全文");
        tooLarge.setScope("document");
        tooLarge.setDocumentHtml("字".repeat(1001));

        InvalidRequestException tooLargeError = assertThrows(InvalidRequestException.class,
            () -> AiAssistantService.validateAndNormalize(tooLarge, limitedSettings));
        assertTrue(tooLargeError.getMessage().contains("1000"));
    }

    @Test
    void selectionScopeRequiresSelectedContent() {
        AiSettings settings = new AiSettings(
            AiModelSettings.defaults().normalized(),
            BehaviorSettings.defaults().normalized()
        );
        AssistantChatRequest request = new AssistantChatRequest();
        request.setInstruction("請潤飾");
        request.setScope("selection");

        InvalidRequestException error = assertThrows(InvalidRequestException.class,
            () -> AiAssistantService.validateAndNormalize(request, settings));
        assertTrue(error.getMessage().contains("沒有選取"));
    }

    @Test
    void rejectsRequestsWhenPluginIsDisabled() {
        AiModelSettings ai = AiModelSettings.defaults();
        ai.setEnabled(false);
        AiSettings settings = new AiSettings(ai.normalized(), BehaviorSettings.defaults().normalized());
        AssistantChatRequest request = new AssistantChatRequest();
        request.setInstruction("請改寫");
        request.setScope("document");
        request.setDocumentHtml("<p>文章</p>");

        InvalidRequestException error = assertThrows(InvalidRequestException.class,
            () -> AiAssistantService.validateAndNormalize(request, settings));
        assertTrue(error.getMessage().contains("停用"));
    }

    @Test
    void promptBuilderKeepsScopeBoundariesAndHistory() {
        AiPromptBuilder builder = new AiPromptBuilder();
        BehaviorSettings behavior = BehaviorSettings.defaults().normalized();
        AssistantChatRequest request = new AssistantChatRequest();
        request.setInstruction("請讓語氣更專業");
        request.setScope("selection");
        request.setTitle("測試文章");
        request.setLocale("zh-TW");
        request.setSelectionKind("inline");
        request.setSelectionText("原本的文字");
        request.setSelectionHtml("<strong>原本</strong>的文字");
        request.setDocumentContext("整篇文章的上下文");
        ChatTurn turn = new ChatTurn();
        turn.setRole("user");
        turn.setContent("上一輪問題");
        request.setHistory(List.of(turn));

        String system = builder.systemPrompt(behavior);
        String user = builder.userPrompt(request, behavior);

        assertTrue(system.contains("輸出欄位語意"));
        assertTrue(system.contains("結構化輸出 Schema"));
        assertTrue(user.contains("【編輯範圍】selection"));
        assertTrue(user.contains("<strong>原本</strong>的文字"));
        assertTrue(user.contains("不可直接改寫全文"));
        assertTrue(user.contains("上一輪問題"));
        assertTrue(user.contains("請讓語氣更專業"));
        assertFalse(user.contains("【文章全文 HTML】"));
        assertNotNull(user);
    }

    @Test
    void statusReportsLanguageAndCoverAvailability() {
        AiSettingsService settingsService = mock(AiSettingsService.class);
        LanguageModelClient client = mock(LanguageModelClient.class);
        CoverImageService coverImageService = mock(CoverImageService.class);
        AiAssistantService service = new AiAssistantService(
            settingsService, client, new AiPromptBuilder(), new AiResponseParser(), coverImageService
        );
        AiSettings settings = AiSettings.defaults();
        when(settingsService.fetch()).thenReturn(Mono.just(settings));
        when(client.check(null)).thenReturn(Mono.just(
            new AiModelAvailability(true, "AI Foundation 預設模型", "")
        ));
        when(coverImageService.check(settings.cover())).thenReturn(Mono.just(
            new AiModelAvailability(true, "AI Foundation 預設圖片模型", "")
        ));

        AssistantStatus status = service.status().block(Duration.ofSeconds(5));

        assertNotNull(status);
        assertTrue(status.configured());
        assertEquals("AI Foundation", status.provider());
        assertEquals("AI Foundation 預設模型", status.model());
        assertEquals("", status.reason());
        assertTrue(status.coverEnabled());
        assertTrue(status.coverConfigured());
        assertEquals("AI Foundation 預設圖片模型", status.coverModel());
        assertEquals("", status.coverReason());
        assertEquals("auto", status.coverDefaultStyle());
        assertEquals("16:9", status.coverDefaultAspectRatio());
    }

    @Test
    void statusReportsDisabledLanguageAssistantWhileKeepingCoverAvailable() {
        AiSettingsService settingsService = mock(AiSettingsService.class);
        LanguageModelClient client = mock(LanguageModelClient.class);
        CoverImageService coverImageService = mock(CoverImageService.class);
        AiAssistantService service = new AiAssistantService(
            settingsService, client, new AiPromptBuilder(), new AiResponseParser(), coverImageService
        );
        AiModelSettings ai = AiModelSettings.defaults();
        ai.setEnabled(false);
        AiSettings settings = new AiSettings(ai.normalized(), BehaviorSettings.defaults().normalized());
        when(settingsService.fetch()).thenReturn(Mono.just(settings));
        when(coverImageService.check(settings.cover())).thenReturn(Mono.just(
            new AiModelAvailability(true, "cover-model", "")
        ));

        AssistantStatus status = service.status().block(Duration.ofSeconds(5));

        assertNotNull(status);
        assertFalse(status.enabled());
        assertFalse(status.configured());
        assertEquals("AI Foundation", status.provider());
        assertTrue(status.reason().contains("停用"));
        assertTrue(status.coverConfigured());
        assertEquals("cover-model", status.coverModel());
    }

    @Test
    void statusReportsDisabledCoverGeneration() {
        AiSettingsService settingsService = mock(AiSettingsService.class);
        LanguageModelClient client = mock(LanguageModelClient.class);
        CoverImageService coverImageService = mock(CoverImageService.class);
        AiAssistantService service = new AiAssistantService(
            settingsService, client, new AiPromptBuilder(), new AiResponseParser(), coverImageService
        );
        CoverSettings cover = CoverSettings.defaults();
        cover.setEnabled(false);
        AiSettings settings = new AiSettings(
            AiModelSettings.defaults().normalized(),
            BehaviorSettings.defaults().normalized(),
            cover.normalized()
        );
        when(settingsService.fetch()).thenReturn(Mono.just(settings));
        when(client.check(null)).thenReturn(Mono.just(
            new AiModelAvailability(true, "AI Foundation 預設模型", "")
        ));
        when(coverImageService.check(settings.cover())).thenReturn(Mono.just(
            new AiModelAvailability(false, "AI Foundation 預設圖片模型", "封面圖生成已在設定中停用。")
        ));

        AssistantStatus status = service.status().block(Duration.ofSeconds(5));

        assertNotNull(status);
        assertTrue(status.configured());
        assertFalse(status.coverEnabled());
        assertFalse(status.coverConfigured());
        assertTrue(status.coverReason().contains("停用"));
    }

    @Test
    void chatReturnsModelReasoningSummary() {
        AiSettingsService settingsService = mock(AiSettingsService.class);
        LanguageModelClient client = mock(LanguageModelClient.class);
        CoverImageService coverImageService = mock(CoverImageService.class);
        AiAssistantService service = new AiAssistantService(
            settingsService, client, new AiPromptBuilder(), new AiResponseParser(), coverImageService
        );
        when(settingsService.fetch()).thenReturn(Mono.just(AiSettings.defaults()));
        when(client.generateText(
            any(AiModelSettings.class), anyString(), anyString(), anyString()
        )).thenReturn(Mono.just(new ModelGenerationResult(
            "",
            Map.of(
                "reply", "完成",
                "action", "none",
                "replacementHtml", "",
                "summary", ""
            ),
            "先分析文章，再整理回覆"
        )));

        AssistantChatRequest request = new AssistantChatRequest();
        request.setInstruction("請分析這篇文章");
        request.setScope("document");
        request.setDocumentHtml("<p>文章內容</p>");

        AssistantChatResponse response = service.chat(request).block(Duration.ofSeconds(5));

        assertNotNull(response);
        assertEquals("完成", response.reply());
        assertEquals("先分析文章，再整理回覆", response.reasoning());
    }
}
