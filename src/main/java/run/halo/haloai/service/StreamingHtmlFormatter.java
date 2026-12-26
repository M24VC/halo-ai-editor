package run.halo.haloai.service;

import org.springframework.util.StringUtils;

/**
 * Accumulates streamed HTML and exposes safe partial snapshots for live editor updates.
 */
public class StreamingHtmlFormatter {

    private final StringBuilder raw = new StringBuilder();

    public String accept(String delta) {
        if (delta != null && !delta.isEmpty()) {
            raw.append(delta);
        }
        return snapshot();
    }

    public String snapshot() {
        String candidate = stripLeadingFence(raw.toString());
        return HtmlSanitizer.sanitize(candidate, true);
    }

    public String finish() {
        String candidate = stripTrailingFence(stripLeadingFence(raw.toString()));
        return HtmlSanitizer.sanitize(candidate, true);
    }

    public int visibleChars() {
        return HtmlSanitizer.textLength(snapshot());
    }

    public int textChars() {
        return HtmlSanitizer.textLength(finish());
    }

    private String stripLeadingFence(String value) {
        String result = value == null ? "" : value;
        int start = 0;
        while (start < result.length() && Character.isWhitespace(result.charAt(start))) {
            start++;
        }
        if (!result.startsWith("```", start)) {
            return result;
        }
        int lineEnd = result.indexOf('\n', start + 3);
        if (lineEnd >= 0) {
            return result.substring(lineEnd + 1);
        }
        String suffix = result.substring(start + 3).trim();
        String lower = suffix.toLowerCase();
        if (suffix.isEmpty() || "html".equals(lower) || "html".startsWith(lower)) {
            return "";
        }
        return result;
    }

    private String stripTrailingFence(String value) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        String result = value.stripTrailing();
        if (!result.endsWith("```")) {
            return result;
        }
        return result.substring(0, result.length() - 3).stripTrailing();
    }
}