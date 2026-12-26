package run.halo.haloai.service;

import java.util.regex.Pattern;
import org.springframework.util.StringUtils;

/**
 * Defense-in-depth HTML cleanup before AI output reaches the rich text editor.
 * The editor schema still validates every inserted node and mark.
 */
public final class HtmlSanitizer {

    private static final Pattern COMMENT = Pattern.compile("(?s)<!--.*?-->");
    private static final Pattern HEAD = Pattern.compile("(?is)<head\\b[^>]*>.*?</head\\s*>");
    private static final Pattern BODY = Pattern.compile("(?is)<body\\b[^>]*>(.*?)</body\\s*>");
    private static final Pattern DANGEROUS_BLOCK = Pattern.compile(
        "(?is)<\\s*(script|style|iframe|object|embed|form|textarea|select|button|svg|math|template|noscript|link|meta|base)\\b[^>]*>.*?<\\s*/\\s*\\1\\s*>");
    private static final Pattern DANGEROUS_TAG = Pattern.compile(
        "(?is)<\\s*/?\\s*(script|style|iframe|object|embed|form|textarea|select|button|svg|math|template|noscript|link|meta|base)\\b[^>]*>");
    private static final Pattern EVENT_ATTRIBUTE = Pattern.compile(
        "(?is)\\s+on[a-z0-9_-]+\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)");
    private static final Pattern DANGEROUS_ATTRIBUTE = Pattern.compile(
        "(?is)\\s+(srcdoc|formaction|action|http-equiv)\\s*=\\s*(\"[^\"]*\"|'[^']*'|[^\\s>]+)");
    private static final Pattern DANGEROUS_QUOTED_URL = Pattern.compile(
        "(?is)\\b(href|src|xlink:href)\\s*=\\s*(\"|')\\s*(?:javascript|vbscript|data\\s*:\\s*text/html)[^\"']*\\2");
    private static final Pattern DANGEROUS_UNQUOTED_URL = Pattern.compile(
        "(?is)\\b(href|src|xlink:href)\\s*=\\s*(?:javascript|vbscript|data\\s*:\\s*text/html)[^\\s>]*");
    private static final Pattern DOCTYPE = Pattern.compile("(?is)<!DOCTYPE[^>]*>");
    private static final Pattern WRAPPER_TAG = Pattern.compile("(?is)<\\s*/?\\s*(html|head|body)\\b[^>]*>");

    private HtmlSanitizer() {
    }

    public static String sanitize(String html, boolean extractDocumentBody) {
        if (!StringUtils.hasText(html)) {
            return "";
        }
        String result = html.trim();
        if (extractDocumentBody) {
            var bodyMatcher = BODY.matcher(result);
            if (bodyMatcher.find()) {
                result = bodyMatcher.group(1);
            }
        }

        result = DOCTYPE.matcher(result).replaceAll("");
        result = COMMENT.matcher(result).replaceAll("");
        result = HEAD.matcher(result).replaceAll("");
        String previous;
        do {
            previous = result;
            result = DANGEROUS_BLOCK.matcher(result).replaceAll("");
        } while (!result.equals(previous));
        result = DANGEROUS_TAG.matcher(result).replaceAll("");
        result = EVENT_ATTRIBUTE.matcher(result).replaceAll("");
        result = DANGEROUS_ATTRIBUTE.matcher(result).replaceAll("");
        result = DANGEROUS_QUOTED_URL.matcher(result).replaceAll("$1=\"#\"");
        result = DANGEROUS_UNQUOTED_URL.matcher(result).replaceAll("$1=\"#\"");
        result = WRAPPER_TAG.matcher(result).replaceAll("");
        return result.trim();
    }

    public static int textLength(String html) {
        if (!StringUtils.hasText(html)) {
            return 0;
        }
        String plain = html
            .replaceAll("(?s)<[^>]+>", "")
            .replace("&nbsp;", " ")
            .replace("&#160;", " ")
            .replace("\u00A0", " ")
            .trim();
        return plain.codePointCount(0, plain.length());
    }
    public static boolean hasVisibleContent(String html) {
        if (!StringUtils.hasText(html)) {
            return false;
        }
        String plain = html
            .replaceAll("(?s)<[^>]+>", "")
            .replace("&nbsp;", " ")
            .replace("&#160;", " ")
            .replace("\u00A0", " ")
            .trim();
        return !plain.isEmpty();
    }
}

