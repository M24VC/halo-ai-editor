package run.halo.haloai.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HtmlSanitizerTest {

    @Test
    void removesActiveContentAndEventHandlers() {
        String dirty = """
            <p onclick="alert(1)">安全文字</p>
            <script>alert('x')</script>
            <iframe src="https://example.com"></iframe>
            <a href="javascript:alert(2)">連結</a>
            <img src="x" onerror="alert(3)">
            """;

        String clean = HtmlSanitizer.sanitize(dirty, false);

        assertTrue(clean.contains("<p>安全文字</p>"));
        assertTrue(clean.contains("href=\"#\""));
        assertFalse(clean.contains("script"));
        assertFalse(clean.contains("iframe"));
        assertFalse(clean.contains("onclick"));
        assertFalse(clean.contains("onerror"));
        assertFalse(clean.toLowerCase().contains("javascript:"));
    }

    @Test
    void extractsBodyForDocumentScopeAndRemovesWrappers() {
        String html = "<!DOCTYPE html><html><head><title>x</title></head><body><h2>標題</h2><p>內容</p></body></html>";

        String clean = HtmlSanitizer.sanitize(html, true);

        assertEquals("<h2>標題</h2><p>內容</p>", clean);
    }

    @Test
    void detectsVisibleContent() {
        assertTrue(HtmlSanitizer.hasVisibleContent("<p>Hello</p>"));
        assertFalse(HtmlSanitizer.hasVisibleContent("<p> &nbsp; </p>"));
    }
}
