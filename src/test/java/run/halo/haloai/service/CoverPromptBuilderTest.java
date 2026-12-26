package run.halo.haloai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import run.halo.haloai.dto.CoverGenerateRequest;

class CoverPromptBuilderTest {

    @Test
    void includesArticleContextStyleAspectRatioAndSafetyRules() {
        CoverPromptBuilder builder = new CoverPromptBuilder();
        CoverGenerateRequest request = new CoverGenerateRequest();
        request.setTitle("用 AI 整理你的閱讀筆記");
        request.setExcerpt("把散落的筆記整理成可以回顧的知識系統。");
        request.setInstruction("想要溫暖的桌面與書本");

        CoverPrompt prompt = builder.build(request, "editorial", "16:9");

        assertTrue(prompt.prompt().contains("用 AI 整理你的閱讀筆記"));
        assertTrue(prompt.prompt().contains("把散落的筆記整理成可以回顧的知識系統。"));
        assertTrue(prompt.prompt().contains("溫暖的桌面與書本"));
        assertTrue(prompt.prompt().contains("SELECTED VISUAL STYLE — editorial"));
        assertTrue(prompt.prompt().contains("Art-directed magazine aesthetic"));
        assertTrue(prompt.prompt().contains("16:9"));
        assertTrue(prompt.prompt().contains("Do not include any text"));
        assertTrue(prompt.prompt().contains("watermarks"));
        assertTrue(prompt.negativePrompt().contains("robot mascot"));
        assertTrue(prompt.negativePrompt().contains("shield icon"));
    }

    @Test
    void placesStyleAndAuthorDirectionBeforeArticleTopic() {
        CoverPromptBuilder builder = new CoverPromptBuilder();
        CoverGenerateRequest request = new CoverGenerateRequest();
        request.setTitle("一篇關於人工智慧的文章");
        request.setExcerpt("文章內容應該只是主題參考。");
        request.setInstruction("請畫成安靜的紙雕場景");

        String prompt = builder.build(request, "minimal", "16:9").prompt();
        int styleIndex = prompt.indexOf("SELECTED VISUAL STYLE");
        int instructionIndex = prompt.indexOf("請畫成安靜的紙雕場景");
        int topicIndex = prompt.indexOf("ARTICLE TOPIC");

        assertTrue(styleIndex >= 0);
        assertTrue(instructionIndex > styleIndex);
        assertTrue(topicIndex > instructionIndex);
    }

    @Test
    void eachVisualStyleProducesADistinctPromptAndNegativePrompt() {
        CoverPromptBuilder builder = new CoverPromptBuilder();
        CoverGenerateRequest request = new CoverGenerateRequest();
        request.setTitle("測試標題");

        Map<String, CoverPrompt> prompts = new LinkedHashMap<>();
        for (String style : List.of("auto", "editorial", "minimal", "illustration", "photography", "tech")) {
            prompts.put(style, builder.build(request, style, "16:9"));
        }

        long distinctOpenings = prompts.values().stream()
            .map(prompt -> prompt.prompt().lines().findFirst().orElse(""))
            .distinct()
            .count();
        assertEquals(6, distinctOpenings);
        assertTrue(prompts.get("minimal").prompt().contains("minimalist fine-art"));
        assertTrue(prompts.get("illustration").prompt().contains("hand-crafted editorial illustration"));
        assertTrue(prompts.get("photography").prompt().contains("realistic editorial photograph"));
        assertTrue(prompts.get("tech").prompt().contains("modern technology editorial"));
        assertTrue(prompts.get("minimal").negativePrompt().contains("busy icon grid"));
        assertTrue(prompts.get("photography").negativePrompt().contains("digital illustration"));
        assertTrue(prompts.get("tech").negativePrompt().contains("cluttered icon collage"));
    }

    @Test
    void keepsGenericTechnologyClichesOutOfPositivePrompts() {
        CoverPromptBuilder builder = new CoverPromptBuilder();
        CoverGenerateRequest request = new CoverGenerateRequest();
        request.setTitle("一篇關於人工智慧的文章");
        request.setExcerpt("討論 AI 工具與工作流程。");

        for (String style : List.of("auto", "editorial", "minimal", "illustration", "photography")) {
            CoverPrompt prompt = builder.build(request, style, "16:9");
            String positive = prompt.prompt().toLowerCase(Locale.ROOT);
            String negative = prompt.negativePrompt().toLowerCase(Locale.ROOT);

            assertFalse(positive.contains("robot"), style);
            assertFalse(positive.contains("shield"), style);
            assertFalse(positive.contains("checklist"), style);
            assertFalse(positive.contains("blue neon"), style);
            assertTrue(negative.contains("robot"), style);
            assertTrue(negative.contains("shield"), style);
            assertTrue(negative.contains("checklist"), style);
        }
    }

    @Test
    void fallsBackToAutoStyleAndWideLandscapeWhenValuesAreInvalid() {
        CoverPromptBuilder builder = new CoverPromptBuilder();
        CoverGenerateRequest request = new CoverGenerateRequest();
        request.setTitle("測試標題");

        CoverPrompt prompt = builder.build(request, "unknown", "unknown");

        assertTrue(prompt.prompt().contains("specific contemporary visual language"));
        assertTrue(prompt.prompt().contains("wide landscape"));
        assertTrue(prompt.negativePrompt().contains("generic blue neon"));
    }

    @Test
    void truncatesExtremelyLongContextAndInstruction() {
        CoverPromptBuilder builder = new CoverPromptBuilder();
        CoverGenerateRequest request = new CoverGenerateRequest();
        request.setTitle("A".repeat(300));
        request.setExcerpt("B".repeat(5000));
        request.setInstruction("C".repeat(2000));

        CoverPrompt prompt = builder.build(request, "minimal", "1:1");

        assertTrue(prompt.prompt().contains("…"));
        assertTrue(prompt.prompt().length() < 4000);
    }
}