package run.halo.haloai.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import run.halo.haloai.config.AiModelSettings;
import run.halo.haloai.config.AiSettings;
import run.halo.haloai.config.BehaviorSettings;
import run.halo.haloai.dto.AssistantChatRequest;

class AiAssistantStreamingTest {

    @Test
    void allowsAnEmptyDocumentForFromScratchStreaming() {
        AiSettings settings = new AiSettings(
            AiModelSettings.defaults().normalized(),
            BehaviorSettings.defaults().normalized()
        );
        AssistantChatRequest request = new AssistantChatRequest();
        request.setInstruction("請寫一篇關於時間管理的完整文章");
        request.setScope("document");
        request.setDocumentHtml("");

        AiAssistantService.validateStreamDocumentRequest(request, settings);

        assertTrue(request.getScope().equals("document"));
        assertTrue(request.getDocumentHtml().isEmpty());
        assertTrue(request.getInstruction().contains("時間管理"));
    }

    @Test
    void allowsStreamingASelectionEdit() {
        AiSettings settings = new AiSettings(
            AiModelSettings.defaults().normalized(),
            BehaviorSettings.defaults().normalized()
        );
        AssistantChatRequest request = new AssistantChatRequest();
        request.setInstruction("請把這段改得更精簡");
        request.setScope("selection");
        request.setSelectionText("一段很長很長的文字");
        request.setSelectionHtml("<p>一段很長很長的文字</p>");
        request.setSelectionKind("blocks");

        AiAssistantService.validateStreamRequest(request, settings);

        assertTrue(request.getScope().equals("selection"));
        assertTrue(request.getSelectionText().contains("很長"));
        assertTrue(request.getDocumentHtml().isEmpty());
    }
    @Test
    void streamPromptExplicitlySupportsWritingFromScratch() {
        AiPromptBuilder builder = new AiPromptBuilder();
        AssistantChatRequest request = new AssistantChatRequest();
        request.setInstruction("請寫一篇教學文章");
        request.setTitle("從零開始");
        request.setLocale("zh-TW");
        request.setDocumentHtml("");

        String system = builder.streamDocumentSystemPrompt(BehaviorSettings.defaults().normalized());
        String user = builder.streamDocumentUserPrompt(request, BehaviorSettings.defaults().normalized());

        assertTrue(system.contains("即時寫入模式"));
        assertTrue(system.contains("不要輸出 JSON"));
        assertTrue(user.contains("文章目前是空白的"));
        assertTrue(user.contains("請寫一篇教學文章"));
        assertFalse(user.contains("【目前文章 HTML】"));
    }
}

