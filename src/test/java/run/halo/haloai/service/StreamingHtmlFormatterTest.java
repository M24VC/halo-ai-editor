package run.halo.haloai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StreamingHtmlFormatterTest {

    @Test
    void accumulatesHtmlSnapshots() {
        StreamingHtmlFormatter formatter = new StreamingHtmlFormatter();

        assertEquals("<h2>標題</h2>", formatter.accept("<h2>標題</h2>"));
        assertEquals("<h2>標題</h2><p>第一段</p>", formatter.accept("<p>第一段</p>"));
        assertEquals("<h2>標題</h2><p>第一段</p>", formatter.finish());
    }

    @Test
    void removesCompleteHtmlFenceAroundDocument() {
        StreamingHtmlFormatter formatter = new StreamingHtmlFormatter();
        String input = """
            ```html
            <h2>標題</h2>
            ```
            """;
        formatter.accept(input);
        assertEquals("<h2>標題</h2>", formatter.finish());
    }

    @Test
    void stripsDangerousMarkupAtEverySnapshot() {
        StreamingHtmlFormatter formatter = new StreamingHtmlFormatter();

        String snapshot = formatter.accept("<p>安全</p><script>alert(1)</script><p onclick=\"x\">內容</p>");

        assertTrue(snapshot.contains("安全"));
        assertTrue(snapshot.contains("內容"));
        assertTrue(!snapshot.contains("<script"));
        assertTrue(!snapshot.contains("onclick"));
    }

    @Test
    void countsVisibleUnicodeCharacters() {
        StreamingHtmlFormatter formatter = new StreamingHtmlFormatter();
        formatter.accept("<p>你好😀</p>");

        assertEquals(3, formatter.textChars());
    }

    @Test
    void stripsClosingFenceWhenFinished() {
        StreamingHtmlFormatter formatter = new StreamingHtmlFormatter();
        formatter.accept("<p>文章</p>\n```");

        assertEquals("<p>文章</p>", formatter.finish());
    }
}
