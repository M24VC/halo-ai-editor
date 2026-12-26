package run.halo.haloai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.Test;

class AiResponseParserTest {

    private final AiResponseParser parser = new AiResponseParser(new ObjectMapper());

    @Test
    void parsesStructuredOutputMapAndSanitizesReplacementHtml() {
        ModelGenerationResult generation = new ModelGenerationResult(
            "{\"reply\":\"ignored\"}",
            Map.of(
                "reply", "已替你潤飾選取段落。",
                "action", "replace_selection",
                "replacementHtml", "<p onclick=\"alert(1)\">更流暢的內容</p><script>alert(2)</script>",
                "summary", "潤飾文句"
            )
        );

        ParsedAiResponse parsed = parser.parse(generation, "selection");

        assertEquals("replace_selection", parsed.action());
        assertEquals("<p>更流暢的內容</p>", parsed.replacementHtml());
        assertEquals("潤飾文句", parsed.summary());
        assertFalse(parsed.replacementHtml().contains("script"));
        assertFalse(parsed.replacementHtml().contains("onclick"));
    }

    @Test
    void parsesFencedJsonFallbackWhenStructuredOutputIsAbsent() {
        String raw = """
            ```json
            {
              "reply": "已替你潤飾選取段落。",
              "action": "replace_selection",
              "replacementHtml": "<p>更流暢的內容</p>",
              "summary": "潤飾文句"
            }
            ```
            """;

        ParsedAiResponse parsed = parser.parse(raw, "selection");

        assertEquals("replace_selection", parsed.action());
        assertEquals("<p>更流暢的內容</p>", parsed.replacementHtml());
        assertEquals("潤飾文句", parsed.summary());
    }

    @Test
    void rejectsOutOfScopeActions() {
        String raw = """
            {"reply":"改成全文","action":"replace_document","replacementHtml":"<p>全文</p>","summary":"全文修改"}
            """;

        ParsedAiResponse parsed = parser.parse(raw, "selection");

        assertEquals("none", parsed.action());
        assertEquals("", parsed.replacementHtml());
    }

    @Test
    void fallsBackToPlainTextWhenModelDoesNotReturnJson() {
        ParsedAiResponse parsed = parser.parse("這段文字重點清楚，但第二句稍長。", "selection");

        assertEquals("none", parsed.action());
        assertEquals("這段文字重點清楚，但第二句稍長。", parsed.reply());
    }

    @Test
    void downgradesEmptyReplacementToNoAction() {
        String raw = """
            {"reply":"","action":"replace_document","replacementHtml":"<p> &nbsp; </p>","summary":"空白"}
            """;

        ParsedAiResponse parsed = parser.parse(raw, "document");

        assertEquals("none", parsed.action());
        assertTrue(parsed.reply().contains("沒有回傳"));
    }
}
